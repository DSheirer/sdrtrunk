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
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.DataCandidate;
import io.github.dsheirer.module.analyze.DgpsCandidate;
import io.github.dsheirer.module.analyze.EDACSFlavor;
import io.github.dsheirer.module.analyze.Fsk4BurstCandidate;
import io.github.dsheirer.module.analyze.HvdSmrCandidate;
import io.github.dsheirer.module.analyze.IdenCandidate;
import io.github.dsheirer.module.analyze.OpenSkyCandidate;
import io.github.dsheirer.module.analyze.AFSKMode;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.analyze.OpcodeCount;
import io.github.dsheirer.module.analyze.ProtocolDetails;
import io.github.dsheirer.module.analyze.TetrapolCandidate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies a signal analysis to a survey entry: the protocol and its system details, the channel's role and vendors,
 * the squelch and signaling, and the heuristics that describe a signal that no decoder recognized.
 */
public final class SurveyFingerprint
{
    /**
     * Least protocol score for an identified signal, as the signal analysis panel shows it
     */
    public static final double IDENTIFIED_SCORE = 0.8;
    /**
     * Least protocol score for a possible identification
     */
    public static final double POSSIBLE_SCORE = 0.5;
    /**
     * Least score of a signaling candidate, or of a heuristic used to classify an unrecognized signal
     */
    private static final double SIGNALING_SCORE = 0.8;
    private static final double HEURISTIC_SCORE = 0.5;
    //Narrower of the two FM voice channel widths
    static final double FM_VOICE_MINIMUM_BANDWIDTH = 12_500.0;
    //Paging channel widths
    private static final double PAGER_NARROW_BANDWIDTH = 12_500.0;
    private static final double PAGER_WIDE_BANDWIDTH = 25_000.0;
    //Signal analyzer's CTCSS and DCS signaling candidates
    static final String CTCSS = "CTCSS";
    static final String DCS = "DCS";
    //Land mobile bands, where analog FM voice channels are 12.5 kHz or wider, in Hz: VHF low and high band, UHF, and
    //the 700, 800/850 and 900 MHz bands
    private static final long[][] LAND_MOBILE_BANDS = {
        {30_000_000L, 50_000_000L},
        {138_000_000L, 174_000_000L},
        {300_000_000L, 512_000_000L},
        {698_000_000L, 806_000_000L},
        {806_000_000L, 896_000_000L},
        {896_000_000L, 960_000_000L}
    };
    /**
     * Detail labels of a signal that no protocol decoder recognized: its significant heuristics, and the protocols
     * that its fingerprint resembles
     */
    public static final String SIGNAL_DETAIL = "Signal";
    public static final String FINGERPRINT_DETAIL = "Fingerprint";
    public static final String ANALOG_FM = "Analog FM";
    public static final String CARRIER = "Carrier";
    public static final String WIDEBAND = "Wideband";
    public static final String UNKNOWN = "Unknown";
    /**
     * Protocol of a signal that the paging decoder confirmed
     */
    public static final String PAGER = "POCSAG/FLEX";
    public static final String PAGING = "Paging";
    /**
     * Largest distance of a TETRA carrier from its cell's main carrier frequency that is the main carrier: half the
     * 25 kHz carrier spacing
     */
    private static final long TETRA_CARRIER_TOLERANCE_HZ = 12_500;

    private SurveyFingerprint()
    {
    }

    /**
     * Indicates if the analysis found the signal: it measured the signal above the noise floor, or a protocol decoded
     * it.  A signal as wide as the analysis channel, e.g. a 25 kHz TETRA carrier, fills the passband and leaves no
     * noise floor to measure it against, but its decoded messages show that it's there.
     */
    public static boolean hasSignal(AnalysisSnapshot snapshot)
    {
        if(snapshot == null)
        {
            return false;
        }

        if(snapshot.occupiedBandwidth() > 0 && !Double.isNaN(snapshot.snr()))
        {
            return true;
        }

        CandidateResult best = snapshot.getBestProtocol();
        return best != null && best.score() >= POSSIBLE_SCORE && best.validMessages() > 0;
    }

    /**
     * Applies a completed analysis that found the signal.  A better earlier identification is kept: a later analysis
     * of a quiet moment on the channel doesn't replace it.
     */
    public static void apply(SurveyEntry entry, AnalysisSnapshot snapshot, long time)
    {
        apply(entry, snapshot, time, false);
    }

    /**
     * Applies a completed analysis that found the signal, as apply() does, and adds the opcode counts of the
     * analysis to the signal's opcode inventory
     * @param inventory true to add the counts of the identified protocol's vendor-specific and unrecognized opcodes
     */
    public static void apply(SurveyEntry entry, AnalysisSnapshot snapshot, long time, boolean inventory)
    {
        applyAnalysis(entry, snapshot, time);
        //Also when an earlier identification is kept: the analysis measured the signal's width again
        applyChannelBandwidth(entry);

        if(inventory)
        {
            entry.setOpcodeInventory(true);
            entry.setOpcodes(OpcodeCount.merge(entry.getOpcodes(), getOpcodes(snapshot)));
        }
    }

    /**
     * Opcode counts of the protocol that the analysis identified, or an empty list.  Each analysis decodes its own
     * samples, so the counts of successive analyses of a signal add up.
     */
    static List<OpcodeCount> getOpcodes(AnalysisSnapshot snapshot)
    {
        CandidateResult best = snapshot != null ? snapshot.getBestProtocol() : null;
        return best != null && best.score() >= POSSIBLE_SCORE ? best.opcodes() : List.of();
    }

    /**
     * Applies a re-evaluation that the user asked for: a completed analysis that found the signal replaces the
     * signal's identification and measured width, rather than keeping a stronger earlier identification as apply()
     * does.
     */
    public static void reapply(SurveyEntry entry, AnalysisSnapshot snapshot, long time)
    {
        reapply(entry, snapshot, time, false);
    }

    /**
     * Applies a re-evaluation as reapply() does.  The re-evaluation's opcode counts replace the signal's opcode
     * inventory, since it decodes samples that earlier analyses may have decoded too.
     * @param inventory true to replace the inventory with the re-evaluation's counts
     */
    public static void reapply(SurveyEntry entry, AnalysisSnapshot snapshot, long time, boolean inventory)
    {
        if(inventory)
        {
            entry.setOpcodeInventory(true);
            entry.setOpcodes(getOpcodes(snapshot));
        }

        entry.setProtocol(null);
        entry.setConfidence(0.0);
        //The re-evaluation may analyze the samples that the evidence is from
        entry.setEvidence(null);
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        applyAnalysis(entry, snapshot, time);

        if(snapshot.occupiedBandwidth() > 0)
        {
            entry.setBandwidth(snapshot.occupiedBandwidth());
        }

        applyChannelBandwidth(entry);
        restoreStatus(entry);
    }

    /** Retain confirmed traffic modes between captures of the same channel. */
    private static boolean mergePhases(SurveyEntry entry, CandidateResult next)
    {
        String previous = entry.getProtocol();
        boolean mixed = MixedP25.NAME.equals(previous);
        if(!MixedP25.isSinglePhase(next.name()) || (!mixed && (!MixedP25.isSinglePhase(previous) ||
            MixedP25.isPhaseOne(previous) == MixedP25.isPhaseOne(next.name()))) ||
            "Control".equals(entry.getChannelType()) ||
            "Control".equals(next.detailValues().get(ProtocolDetails.CHANNEL_TYPE)) ||
            !MixedP25.compatible(entry.getDetails(), next.detailValues()))
        {
            return false;
        }

        Map<String,String> details = new LinkedHashMap<>(entry.getDetails());
        next.detailValues().forEach(details::putIfAbsent);
        details.remove(ProtocolDetails.CHANNEL_TYPE);
        String vendor = details.remove(ProtocolDetails.VENDOR);
        if(vendor != null)
        {
            entry.setVendors(vendor);
        }
        if(!mixed)
        {
            details.put(MixedP25.MODES, MixedP25.modes(MixedP25.isPhaseOne(previous) ? previous : next.name()));
            entry.setConfidence(Math.min(entry.getConfidence(), next.score()));
        }
        entry.setDetails(details);
        entry.setProtocol(MixedP25.NAME);
        entry.setChannelType("Traffic");
        return true;
    }

    private static void applyAnalysis(SurveyEntry entry, AnalysisSnapshot snapshot, long time)
    {
        long previousFrequency = entry.getFrequency();
        entry.setAnalyses(entry.getAnalyses() + 1);
        entry.setLastAnalyzed(time);

        if(snapshot.channelFrequency() > 0)
        {
            entry.setFrequency(snapshot.channelFrequency());
        }

        if(snapshot.occupiedBandwidth() > 0)
        {
            //The first analysis replaces the detector's width, which can span neighbors.  Later analyses only widen
            //it: an analysis that catches a burst's edge, or a quiet moment on a channel that isn't on the air all of
            //the time, e.g. a repeater input, measures it narrower than it is.
            entry.setBandwidth(entry.getAnalyses() <= 1 ? snapshot.occupiedBandwidth() :
                Math.max(entry.getBandwidth(), snapshot.occupiedBandwidth()));
        }

        List<String> heuristics = new ArrayList<>();
        List<String> significant = new ArrayList<>();
        String fingerprint = null;

        for(HeuristicResult heuristic: snapshot.heuristics())
        {
            String label = heuristic.heuristic().getLabel();
            String value = heuristic.value() != null ? heuristic.value() : "";

            //A heuristic that didn't apply says nothing
            if(!heuristic.isMeasurement() && heuristic.score() <= 0 && value.isEmpty())
            {
                continue;
            }

            if(heuristic.heuristic() == HeuristicResult.Heuristic.FINGERPRINT)
            {
                fingerprint = value.isEmpty() ? null : value;
            }
            else if(!heuristic.isMeasurement() && heuristic.score() >= HEURISTIC_SCORE &&
                    heuristic.heuristic() != HeuristicResult.Heuristic.SIGNAL)
            {
                significant.add(value.isEmpty() ? label : label + " " + value);
            }

            if(heuristic.isMeasurement())
            {
                heuristics.add(label + ": " + value);
            }
            else
            {
                heuristics.add(label + ": " + Math.round(heuristic.score() * 100) + "%" +
                    (value.isEmpty() ? "" : " " + value));
            }
        }

        List<String> signaling = new ArrayList<>();

        for(CandidateResult result: snapshot.candidates())
        {
            if(result.group() == CandidateGroup.SIGNALING && result.score() >= SIGNALING_SCORE)
            {
                signaling.add(result.details() != null ? result.name() + " " + result.details() : result.name());
            }
        }

        CandidateResult best = snapshot.getBestProtocol();
        double score = best != null ? best.score() : 0.0;
        CandidateResult pager = null;

        for(CandidateResult result: snapshot.candidates())
        {
            if(CandidateFactory.PAGER.equals(result.name()) && result.score() >= SIGNALING_SCORE)
            {
                pager = result;
            }
        }

        //A confirmed pager is the signal's protocol, unless a protocol decoder identified the signal
        boolean isPager = pager != null && score < IDENTIFIED_SCORE;

        if(isPager)
        {
            score = Math.max(score, pager.score());
        }

        //Keep a stronger earlier identification
        if(entry.getProtocol() != null && score < entry.getConfidence() && score < IDENTIFIED_SCORE)
        {
            restoreStatus(entry);
            return;
        }

        //A quiet moment says nothing about the signal: keep what an earlier analysis measured
        boolean keepDescription = !isPager && score < POSSIBLE_SCORE && significant.isEmpty() && fingerprint == null &&
            signaling.isEmpty() && UNKNOWN.equals(entry.getProtocol()) && !entry.getDetails().isEmpty();

        if(keepDescription)
        {
            restoreStatus(entry);
            return;
        }

        entry.setHeuristics(heuristics);

        if(isPager)
        {
            signaling.removeIf(name -> name.startsWith(CandidateFactory.PAGER));
            entry.setSignaling(signaling);
            entry.setStatus(SurveyEntry.Status.IDENTIFIED);
            entry.setProtocol(PAGER);
            entry.setConfidence(pager.score());
            entry.setChannelType(PAGING);
            entry.setVendors(null);
            entry.setDetails(new LinkedHashMap<>(pager.detailValues()));
            return;
        }

        entry.setSignaling(signaling);

        if(best != null && score >= POSSIBLE_SCORE)
        {
            if(score >= IDENTIFIED_SCORE && entry.getConfidence() >= IDENTIFIED_SCORE &&
                previousFrequency == entry.getFrequency() && mergePhases(entry, best))
            {
                entry.setStatus(SurveyEntry.Status.IDENTIFIED);
                return;
            }

            entry.setStatus(score >= IDENTIFIED_SCORE ? SurveyEntry.Status.IDENTIFIED : SurveyEntry.Status.POSSIBLE);
            String previousProtocol = entry.getProtocol();
            //A short analysis may not find the addressing of an EDACS control channel that an earlier one did
            boolean keepFlavor = EDACSFlavor.isMoreSpecific(previousProtocol, best.name());
            entry.setProtocol(keepFlavor ? previousProtocol : best.name());
            entry.setConfidence(score);

            //A signal that fills the analysis passband isn't measured: its width is the detector's, which can span
            //its neighbors too.  An identified signal gets its protocol's channel width in apply().
            double nominal = getNominalBandwidth(best.name());

            if(snapshot.occupiedBandwidth() <= 0 && !Double.isNaN(nominal))
            {
                entry.setBandwidth(nominal);
            }

            Map<String,String> details = new LinkedHashMap<>(best.detailValues());

            if(keepFlavor)
            {
                entry.getDetails().forEach(details::putIfAbsent);
            }

            //A short subsequent capture of the same station may miss its periodic position pages.
            String station = details.get(ProtocolDetails.REFERENCE_STATION);
            if(DgpsCandidate.NAME.equals(best.name()) && best.name().equals(previousProtocol) &&
                station != null && station.equals(entry.getDetails().get(ProtocolDetails.REFERENCE_STATION)) &&
                entry.getDetails().containsKey(ProtocolDetails.SOURCE_LOCATION))
            {
                details.putIfAbsent(ProtocolDetails.SOURCE_LOCATION, entry.getDetails().get(ProtocolDetails.SOURCE_LOCATION));
            }

            String channelType = details.remove(ProtocolDetails.CHANNEL_TYPE);
            entry.setVendors(details.remove(ProtocolDetails.VENDOR));
            entry.setDetails(details);
            entry.setChannelType(getTrunkedChannelType(entry,
                channelType != null ? channelType : getDefaultChannelType(best.name())));
            return;
        }

        Map<String,String> unrecognized = new LinkedHashMap<>();

        if(!significant.isEmpty())
        {
            unrecognized.put(SIGNAL_DETAIL, String.join(", ", significant));
        }

        if(fingerprint != null)
        {
            unrecognized.put(FINGERPRINT_DETAIL, fingerprint);
        }

        entry.setDetails(unrecognized);
        entry.setVendors(null);

        //Classify a signal that no protocol decoder recognized from its heuristics and signaling
        double voice = score(snapshot, HeuristicResult.Heuristic.VOICE);
        double inverted = score(snapshot, HeuristicResult.Heuristic.INVERTED_VOICE);

        if(!signaling.isEmpty() || voice >= HEURISTIC_SCORE || inverted >= HEURISTIC_SCORE)
        {
            entry.setStatus(SurveyEntry.Status.IDENTIFIED);
            entry.setProtocol(inverted > voice && inverted >= HEURISTIC_SCORE ? ANALOG_FM + " (inverted)" : ANALOG_FM);
            entry.setConfidence(Math.max(Math.max(voice, inverted), signaling.isEmpty() ? 0.0 : SIGNALING_SCORE));
            entry.setChannelType("Voice");
        }
        else if(score(snapshot, HeuristicResult.Heuristic.CARRIER) >= HEURISTIC_SCORE)
        {
            entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
            entry.setProtocol(CARRIER);
            entry.setConfidence(score(snapshot, HeuristicResult.Heuristic.CARRIER));
            entry.setChannelType(null);
        }
        else if(score(snapshot, HeuristicResult.Heuristic.WIDEBAND) >= HEURISTIC_SCORE)
        {
            entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
            entry.setProtocol(WIDEBAND);
            entry.setConfidence(score(snapshot, HeuristicResult.Heuristic.WIDEBAND));
            entry.setChannelType(null);
        }
        else
        {
            entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
            entry.setProtocol(UNKNOWN);
            entry.setConfidence(0.0);
            entry.setChannelType(null);
        }
    }

    /**
     * Indicates if the protocol describes a signal that no decoder identified, however sure the description is
     */
    static boolean isDescription(String protocol)
    {
        return CARRIER.equals(protocol) || WIDEBAND.equals(protocol) || UNKNOWN.equals(protocol);
    }

    /**
     * Status of an entry after an analysis that didn't change its identification
     */
    public static void restoreStatus(SurveyEntry entry)
    {
        if(entry.getStatus() == SurveyEntry.Status.ANALYZING)
        {
            if(entry.getProtocol() == null)
            {
                entry.setStatus(SurveyEntry.Status.DETECTED);
            }
            else if(isDescription(entry.getProtocol()))
            {
                entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
            }
            else if(entry.getConfidence() >= IDENTIFIED_SCORE || ANALOG_FM.equals(entry.getProtocol()))
            {
                entry.setStatus(SurveyEntry.Status.IDENTIFIED);
            }
            else if(entry.getConfidence() >= POSSIBLE_SCORE)
            {
                entry.setStatus(SurveyEntry.Status.POSSIBLE);
            }
            else
            {
                entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
            }
        }
    }

    /**
     * Score of a heuristic, or 0
     */
    private static double score(AnalysisSnapshot snapshot, HeuristicResult.Heuristic heuristic)
    {
        for(HeuristicResult result: snapshot.heuristics())
        {
            if(result.heuristic() == heuristic && !result.isMeasurement())
            {
                return result.score();
            }
        }

        return 0.0;
    }

    /**
     * Channel type of a channel of a trunked system: a voice or data channel that isn't a control channel is a
     * traffic channel, which can carry both.  A channel is of a trunked system when it carries the system's identity
     * (e.g. its system or site), or its protocol is only trunked.
     * @param entry with its protocol and details
     * @param channelType from the protocol's messages, or null
     */
    static String getTrunkedChannelType(SurveyEntry entry, String channelType)
    {
        //A TETRA carrier that broadcasts its cell's main carrier is the control channel when it's on that frequency
        long mainCarrier = "TETRA".equals(entry.getProtocol()) ?
            CandidateFactory.parseMHz(entry.getDetails().get(CandidateFactory.TETRA_MAIN_CARRIER)) : 0;

        if(mainCarrier > 0)
        {
            return Math.abs(entry.getFrequency() - mainCarrier) <= TETRA_CARRIER_TOLERANCE_HZ ? "Control" : "Traffic";
        }

        if(("Voice".equals(channelType) || "Data".equals(channelType)) &&
           (SurveySummary.hasLevel(entry) || SurveySummary.isTrunkedProtocol(entry.getProtocol())))
        {
            return "Traffic";
        }

        return channelType;
    }

    /**
     * Width of a protocol's signal in Hertz where the analysis can't measure it: a signal as wide as the analysis
     * passband.  TETRA's 18 ksymbol/s π/4-DQPSK is about 18 kHz wide at 3 dB down, with skirts to 25 kHz.  It's also
     * the width that an identified signal occupies when looking for signals beside it: see getOccupiedBandwidth.
     * @param protocol candidate name
     * @return width in Hertz, or NaN when the protocol's signals are measured
     */
    public static double getNominalBandwidth(String protocol)
    {
        if(IdenCandidate.NAME.equals(protocol))
        {
            //Outer carrier centers are 13.5 kHz apart, plus one 4 kbaud subchannel.
            return 17_500.0;
        }

        if(HvdSmrCandidate.NAME.equals(protocol))
        {
            return 18_800.0;
        }

        return protocol != null && protocol.startsWith("TETRA") ? 18_000.0 : Double.NaN;
    }

    /**
     * Channel width of a protocol in Hertz, which an identified signal of the protocol is given in place of its
     * measured width: a weak signal measures narrower than it is, only its strongest part above the noise, and a
     * signal as wide as the analysis passband isn't measured at all.  E.g. TETRA's 18 ksymbol/s π/4-DQPSK, with its
     * 0.35 root raised cosine, spans 24.3 kHz of its 25 kHz channel.
     *
     * The other FM protocols, analog and with data on the audio, are used on 12.5 and 25 kHz channels, so their measured
     * width is kept.  MPT-1327 is given its 12.5 kHz channel.
     * @param protocol candidate name
     * @return width in Hertz, or NaN when the protocol's signals are measured
     */
    public static double getChannelBandwidth(String protocol)
    {
        if(protocol == null)
        {
            return Double.NaN;
        }

        if(protocol.startsWith("TETRA"))
        {
            return 25_000.0;
        }

        //Data services on 25 kHz channels: AIS and marine DSC on the marine VHF channels, ACARS on the aviation band's,
        //and NOAA SAME on the weather radio channels.  AX.25 (APRS) and the audio modems are carried on FM channels
        //of any width, so they keep their measured width, as FM does.
        if(isDataMode(protocol, DataCandidate.Mode.AIS, DataCandidate.Mode.ACARS, DataCandidate.Mode.DSC,
            DataCandidate.Mode.SAME))
        {
            return 25_000.0;
        }

        return switch(protocol)
        {
            case "P25 Phase 1 C4FM", "P25 Phase 1 LSM", "P25 Phase 2", MixedP25.NAME, "DMR", "NXDN96", "NXDN Type-D", "YSF",
                 "M17", "MPT-1327", TetrapolCandidate.NAME ->
                12_500.0;
            case "NXDN48", "dPMR" -> 6_250.0;
            case HvdSmrCandidate.NAME, IdenCandidate.NAME, OpenSkyCandidate.NAME -> 25_000.0;
            default -> Double.NaN;
        };
    }

    /**
     * Indicates if the protocol is one of the signal analyzer's data modes
     */
    static boolean isDataMode(String protocol, DataCandidate.Mode... modes)
    {
        for(DataCandidate.Mode mode: modes)
        {
            if(mode.getLabel().equals(protocol))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Indicates if the protocol is data carried in FM audio: AX.25 or APRS packet radio, marine DSC, NOAA SAME or an
     * audio modem's waveform
     */
    static boolean isFmData(String protocol)
    {
        return protocol != null && (AFSKMode.isModem(protocol) || DataCandidate.APRS.equals(protocol) ||
            isDataMode(protocol, DataCandidate.Mode.AX25, DataCandidate.Mode.DSC, DataCandidate.Mode.SAME));
    }

    /**
     * Gives an identified signal the channel width of its protocol, when it has one.  Paging is used on 12.5 and 25 kHz
     * channels: a pager signal gets the narrower channel, or the wider when it measures wider than the narrower.
     */
    static void applyChannelBandwidth(SurveyEntry entry)
    {
        if(entry.getStatus() == SurveyEntry.Status.IDENTIFIED)
        {
            double channel = getChannelBandwidth(entry.getProtocol());

            if(!Double.isNaN(channel))
            {
                entry.setBandwidth(channel);
            }
            else if(PAGER.equals(entry.getProtocol()))
            {
                entry.setBandwidth(entry.getBandwidth() > PAGER_NARROW_BANDWIDTH ? PAGER_WIDE_BANDWIDTH :
                    PAGER_NARROW_BANDWIDTH);
            }
            //An FM voice channel is at least 12.5 kHz wide in the land mobile bands, and anywhere that a steady CTCSS
            //tone or DCS code confirms FM voice, so a quiet moment or a weak signal that measures narrower doesn't
            //shrink it below the narrower channel
            else if(hasFmVoiceFloor(entry) && (Double.isNaN(entry.getBandwidth()) ||
                    entry.getBandwidth() < FM_VOICE_MINIMUM_BANDWIDTH))
            {
                entry.setBandwidth(FM_VOICE_MINIMUM_BANDWIDTH);
            }
        }
    }

    /**
     * Indicates if the entry is an FM voice signal whose width is at least the narrower FM voice channel: one in a
     * land mobile band, or one with a CTCSS tone or DCS code
     */
    static boolean hasFmVoiceFloor(SurveyEntry entry)
    {
        return isFmVoice(entry) && (isLandMobileBand(entry.getFrequency()) || hasToneSquelch(entry));
    }

    /**
     * Indicates if the entry is identified as FM voice
     */
    private static boolean isFmVoice(SurveyEntry entry)
    {
        return entry.getProtocol() != null && entry.getProtocol().startsWith(ANALOG_FM);
    }

    /**
     * Indicates if the frequency is in a land mobile band, where analog FM voice channels are 12.5 kHz or wider: VHF
     * low band (30-50 MHz) and high band (138-174 MHz), UHF, and
     * the 700, 800/850 and 900 MHz bands.  A narrower channel there, e.g. 6.25 kHz, carries digital voice.  Elsewhere,
     * e.g. 27 MHz CB, FM channels can be narrower, or the band isn't land mobile, e.g. broadcast FM or airband.
     */
    static boolean isLandMobileBand(long frequency)
    {
        for(long[] band: LAND_MOBILE_BANDS)
        {
            if(frequency >= band[0] && frequency <= band[1])
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Indicates if the entry is an FM voice signal with a CTCSS tone or DCS code that the analyzer measured
     * consistently: the analyzer reports a CTCSS tone only after the same tone persists, and a DCS code only when it
     * decodes one, and the survey lists signaling only once it's confirmed
     */
    static boolean hasToneSquelch(SurveyEntry entry)
    {
        if(!isFmVoice(entry) || entry.getSignaling() == null)
        {
            return false;
        }

        for(String signaling: entry.getSignaling())
        {
            if(isSignaling(signaling, CTCSS) || isSignaling(signaling, DCS))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Indicates if a signaling line of an entry is the analyzer's signaling candidate: its name, then its details
     */
    private static boolean isSignaling(String signaling, String candidate)
    {
        return signaling.equals(candidate) || signaling.startsWith(candidate + " ");
    }

    /**
     * Width that a signal occupies when matching detections to it, merging it with another entry, or looking for
     * signals beside it: its width, but no more than its protocol's nominal width.  An identified TETRA carrier is
     * shown 25 kHz wide, its channel, but its skirts can hold a narrowband signal between two carriers, so it
     * occupies 18 kHz.
     */
    public static double getOccupiedBandwidth(SurveyEntry entry)
    {
        double nominal = getNominalBandwidth(entry.getProtocol());

        if((entry.getStatus() == SurveyEntry.Status.IDENTIFIED || entry.getStatus() == SurveyEntry.Status.POSSIBLE) &&
           !Double.isNaN(nominal) && entry.getBandwidth() > nominal)
        {
            return nominal;
        }

        return entry.getBandwidth();
    }

    /**
     * Role of a channel of the protocol, when the protocol's messages don't say it
     * @param protocol candidate name
     * @return channel type or null
     */
    public static String getDefaultChannelType(String protocol)
    {
        if(protocol == null)
        {
            return null;
        }

        if(EDACSFlavor.parse(protocol) != null)
        {
            return "Control";
        }

        return switch(protocol)
        {
            //These decoders follow only the control channel of their trunking systems
            case "Motorola Type II", "MPT-1327" -> "Control";
            //Every repeater of these systems carries the trunking data with the voice
            case "LTR", "LTR-Net", "Passport" -> "Repeater";
            case "P25 Phase 2", MixedP25.NAME -> "Traffic";
            case "YSF", "dPMR", "M17" -> "Voice";
            case DgpsCandidate.NAME, Fsk4BurstCandidate.NAME, HvdSmrCandidate.NAME -> "Data";
            case "TETRA", IdenCandidate.NAME, OpenSkyCandidate.NAME -> "Trunked";
            case "TETRA DMO" -> "Direct Mode";
            default -> null;
        };
    }
}
