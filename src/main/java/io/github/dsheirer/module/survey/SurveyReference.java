/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.module.survey;

import io.github.dsheirer.module.analyze.MixedP25;
import io.github.dsheirer.module.analyze.DataCandidate;
import io.github.dsheirer.module.analyze.DgpsCandidate;
import io.github.dsheirer.module.analyze.HvdSmrCandidate;
import io.github.dsheirer.module.analyze.IdenCandidate;
import io.github.dsheirer.module.analyze.OpenSkyCandidate;
import io.github.dsheirer.module.analyze.TetrapolCandidate;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex.RankedCandidate;
import io.github.dsheirer.service.radioreference.SiteRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares a survey entry with the radio reference listings of its frequency: the protocol and its flavor, the channel
 * type of a trunked site frequency, and the identity the listing gives (NAC, site, LCN, color code, RAN or tone).
 */
public final class SurveyReference
{
    /**
     * Largest difference between a survey frequency and a listed frequency
     */
    public static final long TOLERANCE_HZ = 3_000;

    private static final Pattern NAC_TONE = Pattern.compile("^([0-9A-Fa-f]{1,3})\\s*NAC$");
    private static final Pattern COLOR_CODE_TONE = Pattern.compile("^CC\\s*(\\d+)");
    private static final Pattern RAN_TONE = Pattern.compile("^(\\d+)\\s*RAN$");
    private static final Pattern PL_TONE = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*PL$");
    private static final Pattern DPL_TONE = Pattern.compile("^(\\d{3})\\s*DPL$");
    private static final Pattern DCS_SIGNALING = Pattern.compile("DCS-(\\d{3})");
    private static final Pattern CTCSS_SIGNALING = Pattern.compile("CTCSS.*?(\\d+(?:\\.\\d+)?)\\s*Hz");
    private static final Pattern HEX_PART = Pattern.compile("x([0-9A-Fa-f]+)");
    private static final Pattern NUMBER = Pattern.compile("(\\d+)");

    private SurveyReference()
    {
    }

    /**
     * Result of a comparison, best first in the ranking
     */
    public enum Status
    {
        LISTED("Listed"),
        MATCH("Match"),
        MISMATCH("Mismatch"),
        NOT_LISTED("Not Listed"),
        PARTIAL("Partial Match");

        private final String mLabel;

        Status(String label)
        {
            mLabel = label;
        }

        /**
         * Rank for choosing between listings and for sorting: lower is a better agreement
         */
        public int getRank()
        {
            return switch(this)
            {
                case MATCH -> 0;
                case PARTIAL -> 1;
                case MISMATCH -> 2;
                case LISTED -> 3;
                case NOT_LISTED -> 4;
            };
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * Comparison of a survey entry with a radio reference listing
     * @param status of the comparison
     * @param candidate listing that the entry was compared with, or null when nothing is listed
     * @param site of a trunked site listing, or null
     * @param distanceKilometers from the user to the listing, or NaN when not known
     * @param agreements what the entry and listing agree on
     * @param differences where the entry and listing differ
     */
    public record Comparison(Status status, FrequencyCandidate candidate, SiteRecord site, double distanceKilometers,
                             List<String> agreements, List<String> differences)
    {
        /**
         * Listed protocol or mode, e.g. Project 25 Phase II or FMN
         */
        public String getListedProtocol()
        {
            return candidate != null ? candidate.mode() : null;
        }
    }

    /**
     * Compares the entry with the listings of its frequency and keeps the best agreement.  Listings come nearest to
     * the user first, and the nearest listing wins a tie.
     * @param entry of the survey
     * @param candidates listed within the tolerance of the entry's frequency
     * @param sites finds a trunked site by radio reference system and site id, or returns null
     * @return comparison
     */
    public static Comparison compare(SurveyEntry entry, List<RankedCandidate> candidates,
                                     BiFunction<Integer,Integer,SiteRecord> sites)
    {
        if(candidates == null || candidates.isEmpty())
        {
            return new Comparison(Status.NOT_LISTED, null, null, Double.NaN, List.of(), List.of());
        }

        Comparison best = null;

        for(RankedCandidate ranked: candidates)
        {
            FrequencyCandidate candidate = ranked.candidate();
            SiteRecord site = candidate.isSiteFrequency() && sites != null ?
                sites.apply(candidate.systemId(), candidate.siteId()) : null;
            Comparison comparison = compare(entry, candidate, site, ranked.distanceKilometers());

            if(best == null || comparison.status().getRank() < best.status().getRank())
            {
                best = comparison;
            }
        }

        return best;
    }

    /**
     * Compares the entry with one listing
     */
    static Comparison compare(SurveyEntry entry, FrequencyCandidate candidate, SiteRecord site, double distance)
    {
        List<String> agreements = new ArrayList<>();
        List<String> differences = new ArrayList<>();
        String listed = candidate.mode() != null ? candidate.mode() : "an unknown mode";
        String protocol = entry.getProtocol();

        if(!isIdentified(protocol))
        {
            return new Comparison(Status.LISTED, candidate, site, distance, agreements, differences);
        }

        Agreement agreement = compareProtocol(entry, candidate, site);

        switch(agreement)
        {
            case NONE ->
            {
                differences.add("Listed as " + listed);
                return new Comparison(Status.MISMATCH, candidate, site, distance, agreements, differences);
            }
            case FAMILY -> differences.add("Listed as " + listed);
            case FULL -> agreements.add(isAnalogTrunkedVoice(protocol, candidate) ?
                "Analog voice channel of a " + listed + " system" : "Protocol: " + listed);
        }

        compareChannelType(entry, candidate, site, agreements, differences);

        if(site != null)
        {
            compareSite(entry, candidate, site, agreements, differences);
        }
        else
        {
            compareTone(entry, candidate.tone(), agreements, differences);
        }

        Status status = differences.isEmpty() ? Status.MATCH : Status.PARTIAL;
        return new Comparison(status, candidate, site, distance, agreements, differences);
    }

    /**
     * Indicates if an analog FM signal is compared with a trunked site's voice channel
     */
    private static boolean isAnalogTrunkedVoice(String protocol, FrequencyCandidate candidate)
    {
        return protocol.startsWith(SurveyFingerprint.ANALOG_FM) && candidate.isSiteFrequency();
    }

    /**
     * Indicates if the survey identified the entry's protocol
     */
    static boolean isIdentified(String protocol)
    {
        return protocol != null && !protocol.equals(SurveyFingerprint.UNKNOWN) &&
            !protocol.equals(SurveyFingerprint.CARRIER) && !protocol.equals(SurveyFingerprint.WIDEBAND);
    }

    /**
     * How far a survey protocol agrees with a listing
     */
    enum Agreement
    {
        FAMILY,
        FULL,
        NONE
    }

    /**
     * Compares the survey protocol with the listed mode, or the listed system type of a trunked site frequency
     */
    static Agreement compareProtocol(SurveyEntry entry, FrequencyCandidate candidate, SiteRecord site)
    {
        String protocol = entry.getProtocol();
        String mode = lower(candidate.mode());
        String voice = site != null ? lower(site.voice()) : "";
        boolean controlListing = candidate.use() != null;
        boolean conventionalFm = mode.equals("fm") || mode.equals("fmn") || mode.equals("fmw") ||
            mode.equals("nfm");

        if(OpenSkyCandidate.NAME.equals(protocol))
        {
            return mode.startsWith("opensky") && !mode.contains("4800") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.startsWith("P25 Phase 1"))
        {
            if(mode.startsWith("project 25") || mode.equals("p25"))
            {
                return Agreement.FULL;
            }

            //A hybrid analog/P25 trunked system carries P25 voice on its voice channels
            if(!controlListing && voice.contains("apco-25"))
            {
                return Agreement.FULL;
            }

            return Agreement.NONE;
        }

        if(protocol.startsWith("P25 Phase 2") || MixedP25.NAME.equals(protocol))
        {
            if(mode.contains("phase ii"))
            {
                return Agreement.FULL;
            }

            return mode.startsWith("project 25") || mode.equals("p25") ? Agreement.FAMILY : Agreement.NONE;
        }

        //A data channel, that may be listed as telemetry or as a channel of the P25 system that it belongs to
        if(protocol.equals(HvdSmrCandidate.NAME))
        {
            if(mode.equals("telm") || mode.contains("data") || mode.contains("hvd"))
            {
                return Agreement.FULL;
            }

            return mode.startsWith("project 25") || mode.equals("p25") ? Agreement.FAMILY : Agreement.NONE;
        }

        //The vendor doesn't tell the flavor: a Connect Plus site also sends Capacity Plus messages
        if(protocol.equals("DMR"))
        {
            return mode.startsWith("dmr") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.startsWith("NXDN"))
        {
            if(!mode.contains("nxdn"))
            {
                return Agreement.NONE;
            }

            boolean listed48 = mode.contains("4800") || mode.contains("nxdn48");
            boolean listed96 = mode.contains("9600") || mode.contains("nxdn96");
            boolean listedTypeD = mode.contains("type d");

            return switch(protocol)
            {
                case "NXDN48" -> listed48 && !listedTypeD ? Agreement.FULL : Agreement.FAMILY;
                case "NXDN96" -> listed96 ? Agreement.FULL : Agreement.FAMILY;
                case "NXDN Type-D" -> listedTypeD ? Agreement.FULL : Agreement.FAMILY;
                default -> Agreement.FAMILY;
            };
        }

        if(protocol.equals("LTR") || protocol.equals("LTR-Net") || protocol.equals("Passport"))
        {
            if(!mode.contains("ltr") && !mode.contains("passport"))
            {
                return Agreement.NONE;
            }

            boolean full = switch(protocol)
            {
                case "LTR" -> mode.contains("standard");
                case "LTR-Net" -> mode.contains("net");
                default -> mode.contains("passport");
            };

            return full ? Agreement.FULL : Agreement.FAMILY;
        }

        if(protocol.equals("Motorola Type II"))
        {
            return mode.contains("motorola type ii") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals("MPT-1327"))
        {
            return mode.contains("mpt") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.startsWith("EDACS"))
        {
            return mode.contains("edacs") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals(IdenCandidate.NAME))
        {
            return mode.startsWith("iden") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals(TetrapolCandidate.NAME))
        {
            return mode.contains("tetrapol") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.startsWith("TETRA"))
        {
            return mode.contains("tetra") && !mode.contains("tetrapol") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals("YSF"))
        {
            return mode.contains("ysf") || mode.contains("fusion") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals("M17"))
        {
            return mode.contains("m17") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.equals("dPMR"))
        {
            return mode.contains("dpmr") ? Agreement.FULL : Agreement.NONE;
        }

        if(protocol.startsWith(SurveyFingerprint.ANALOG_FM))
        {
            if(conventionalFm)
            {
                return Agreement.FULL;
            }

            //Voice channel of an analog trunked system.  An LTR repeater sends its data with the voice, so the survey
            //should have identified it.
            if(!controlListing && candidate.isSiteFrequency() && voice.contains("analog"))
            {
                return mode.contains("ltr") || mode.contains("passport") ? Agreement.FAMILY : Agreement.FULL;
            }

            return Agreement.NONE;
        }

        if(protocol.equals(SurveyFingerprint.PAGER))
        {
            return conventionalFm || mode.equals("telm") ? Agreement.FULL : Agreement.NONE;
        }

        //Data services are listed as telemetry, or by the modulation that carries them: ACARS is AM, and AX.25 (APRS),
        //marine DSC, NOAA SAME and the audio modems are FM audio.  AIS is GMSK, which an FM listing doesn't describe.
        boolean telemetry = mode.equals("telm") || mode.contains("data");

        if(SurveyFingerprint.isDataMode(protocol, DataCandidate.Mode.ACARS))
        {
            return telemetry || mode.equals("am") || mode.contains("acars") ? Agreement.FULL : Agreement.NONE;
        }

        if(SurveyFingerprint.isDataMode(protocol, DataCandidate.Mode.AIS) || DgpsCandidate.NAME.equals(protocol))
        {
            if(telemetry || mode.contains(lower(protocol)))
            {
                return Agreement.FULL;
            }

            return conventionalFm ? Agreement.FAMILY : Agreement.NONE;
        }

        if(SurveyFingerprint.isFmData(protocol))
        {
            return conventionalFm || telemetry ? Agreement.FULL : Agreement.NONE;
        }

        return mode.contains(lower(protocol)) ? Agreement.FULL : Agreement.NONE;
    }

    /**
     * Compares the survey channel type with the listing: a trunked site frequency's use, or a conventional listing.
     * Sites that mark no control channel, e.g. LTR and MPT-1327 sites, can't tell a channel's type.
     */
    private static void compareChannelType(SurveyEntry entry, FrequencyCandidate candidate, SiteRecord site,
                                           List<String> agreements, List<String> differences)
    {
        String channelType = entry.getChannelType();

        if(channelType == null || (site != null && !hasControlChannels(site)))
        {
            return;
        }

        boolean control = channelType.equals("Control");
        boolean trunked = control || channelType.equals("Traffic") ||
            channelType.equals(io.github.dsheirer.module.analyze.CandidateFactory.ENHANCED_DATA_REVERT);

        if(candidate.isSiteFrequency())
        {
            String use = candidate.use();

            if(control)
            {
                if(use != null)
                {
                    agreements.add("Channel: " + use);
                }
                else
                {
                    differences.add("Listed as a voice channel");
                }
            }
            else if(trunked)
            {
                if("Control".equals(use))
                {
                    differences.add("Listed as a control channel");
                }
                else
                {
                    agreements.add("Channel: " + (use != null ? use : "Voice"));
                }
            }
        }
        else if(trunked)
        {
            differences.add("Listed as a conventional frequency");
        }
    }

    /**
     * Compares the survey identity with a trunked site: NAC of a P25 site, LCN of an LTR repeater.  Radio reference
     * site numbers aren't the P25 site ids, so they aren't compared
     */
    private static void compareSite(SurveyEntry entry, FrequencyCandidate candidate, SiteRecord site,
                                    List<String> agreements, List<String> differences)
    {
        String protocol = entry.getProtocol();

        if(protocol.startsWith("P25"))
        {
            Integer nac = hexPart(entry.getDetails().get("NAC"));
            Integer listedNac = parseHex(site.nac());

            if(nac != null && listedNac != null)
            {
                if(nac.equals(listedNac))
                {
                    agreements.add(String.format("NAC: %03X", nac));
                }
                else
                {
                    differences.add(String.format("NAC %03X, listed %03X", nac, listedNac));
                }
            }
        }
        else if(protocol.startsWith("LTR") || protocol.equals("Passport"))
        {
            Integer lcn = decimalPart(entry.getDetails().get("LCN"));

            for(SiteRecord.SiteChannel channel: site.channels())
            {
                if(channel.frequencyHz() == candidate.frequencyHz() && channel.logicalChannelNumber() > 0 &&
                    lcn != null)
                {
                    if(lcn == channel.logicalChannelNumber())
                    {
                        agreements.add("LCN: " + lcn);
                    }
                    else
                    {
                        differences.add("LCN " + lcn + ", listed LCN " + channel.logicalChannelNumber());
                    }

                    break;
                }
            }
        }
    }

    /**
     * Compares the survey identity with a conventional listing's tone: NAC, color code, RAN, CTCSS tone or DCS code.  A tone
     * that the survey didn't detect isn't a difference.
     */
    private static void compareTone(SurveyEntry entry, String tone, List<String> agreements,
                                    List<String> differences)
    {
        if(tone == null || tone.isBlank())
        {
            return;
        }

        tone = tone.trim();
        Matcher matcher;

        if((matcher = NAC_TONE.matcher(tone)).find())
        {
            Integer nac = hexPart(entry.getDetails().get("NAC"));
            int listed = Integer.parseInt(matcher.group(1), 16);
            compareValue("NAC", nac != null ? String.format("%03X", nac) : null, String.format("%03X", listed),
                agreements, differences);
        }
        else if((matcher = COLOR_CODE_TONE.matcher(tone)).find())
        {
            String colorCode = entry.getDetails().get("DCC");

            if(colorCode == null)
            {
                colorCode = entry.getDetails().get("Color Code");
            }

            Integer value = lastNumber(colorCode);
            compareValue("Color code", value != null ? value.toString() : null, matcher.group(1), agreements,
                differences);
        }
        else if((matcher = RAN_TONE.matcher(tone)).find())
        {
            Integer ran = lastNumber(entry.getDetails().get("RAN"));
            compareValue("RAN", ran != null ? ran.toString() : null, matcher.group(1), agreements, differences);
        }
        else if((matcher = PL_TONE.matcher(tone)).find())
        {
            Double listed = Double.parseDouble(matcher.group(1));
            Double detected = null;

            for(String signaling: entry.getSignaling())
            {
                Matcher ctcss = CTCSS_SIGNALING.matcher(signaling);

                if(ctcss.find())
                {
                    detected = Double.parseDouble(ctcss.group(1));
                    break;
                }
            }

            if(detected != null)
            {
                if(Math.abs(detected - listed) < 0.15)
                {
                    agreements.add("Tone: " + matcher.group(1) + " PL");
                }
                else
                {
                    differences.add("Tone " + detected + " Hz, listed " + matcher.group(1) + " PL");
                }
            }
        }
        else if((matcher = DPL_TONE.matcher(tone)).find())
        {
            for(String signaling: entry.getSignaling())
            {
                Matcher dcs = DCS_SIGNALING.matcher(signaling);

                if(dcs.find())
                {
                    if(dcs.group(1).equals(matcher.group(1)))
                    {
                        agreements.add("Code: " + matcher.group(1) + " DPL");
                    }
                    else
                    {
                        differences.add("Code DCS " + dcs.group(1) + ", listed " + matcher.group(1) + " DPL");
                    }

                    break;
                }
            }
        }
    }

    /**
     * Indicates if the site marks any of its frequencies as a control channel
     */
    private static boolean hasControlChannels(SiteRecord site)
    {
        for(SiteRecord.SiteChannel channel: site.channels())
        {
            if(channel.use() != null)
            {
                return true;
            }
        }

        return false;
    }

    private static void compareValue(String label, String detected, String listed, List<String> agreements,
                                     List<String> differences)
    {
        if(detected == null)
        {
            return;
        }

        if(detected.equals(listed))
        {
            agreements.add(label + ": " + listed);
        }
        else
        {
            differences.add(label + " " + detected + ", listed " + listed);
        }
    }

    private static String lower(String text)
    {
        return text != null ? text.toLowerCase(Locale.ROOT).trim() : "";
    }

    /**
     * Hex value of a detail shown as decimal/xHEX, e.g. 677/x2A5
     */
    static Integer hexPart(String value)
    {
        if(value == null)
        {
            return null;
        }

        Matcher matcher = HEX_PART.matcher(value);
        return matcher.find() ? Integer.parseInt(matcher.group(1), 16) : parseHex(value);
    }

    /**
     * Decimal value of a detail shown as decimal/xHEX or as a number, e.g. 5/x05 or 14
     */
    static Integer decimalPart(String value)
    {
        if(value == null)
        {
            return null;
        }

        Matcher matcher = NUMBER.matcher(value);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : null;
    }

    /**
     * Last number in a detail, e.g. 1 of DCC:1
     */
    private static Integer lastNumber(String value)
    {
        if(value == null)
        {
            return null;
        }

        Matcher matcher = NUMBER.matcher(value);
        Integer last = null;

        while(matcher.find())
        {
            last = Integer.parseInt(matcher.group(1));
        }

        return last;
    }

    private static Integer parseHex(String value)
    {
        if(value == null || value.isBlank())
        {
            return null;
        }

        try
        {
            return Integer.parseInt(value.trim(), 16);
        }
        catch(NumberFormatException e)
        {
            return null;
        }
    }
}
