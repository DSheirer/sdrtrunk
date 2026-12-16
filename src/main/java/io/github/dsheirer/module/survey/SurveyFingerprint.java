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

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.analyze.ProtocolDetails;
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

    private SurveyFingerprint()
    {
    }

    /**
     * Indicates if the analysis found the signal
     */
    public static boolean hasSignal(AnalysisSnapshot snapshot)
    {
        return snapshot != null && snapshot.occupiedBandwidth() > 0 && !Double.isNaN(snapshot.snr());
    }

    /**
     * Applies a completed analysis that found the signal.  A better earlier identification is kept: a later analysis
     * of a quiet moment on the channel doesn't replace it.
     */
    public static void apply(SurveyEntry entry, AnalysisSnapshot snapshot, long time)
    {
        entry.setAnalyses(entry.getAnalyses() + 1);
        entry.setLastAnalyzed(time);

        if(snapshot.channelFrequency() > 0)
        {
            entry.setFrequency(snapshot.channelFrequency());
        }

        if(snapshot.occupiedBandwidth() > 0)
        {
            entry.setBandwidth(snapshot.occupiedBandwidth());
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
            entry.setStatus(score >= IDENTIFIED_SCORE ? SurveyEntry.Status.IDENTIFIED : SurveyEntry.Status.POSSIBLE);
            entry.setProtocol(best.name());
            entry.setConfidence(score);

            Map<String,String> details = new LinkedHashMap<>(best.detailValues());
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
        if(("Voice".equals(channelType) || "Data".equals(channelType)) &&
           (SurveySummary.hasLevel(entry) || SurveySummary.isTrunkedProtocol(entry.getProtocol())))
        {
            return "Traffic";
        }

        return channelType;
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

        return switch(protocol)
        {
            //These decoders follow only the control channel of their trunking systems
            case "EDACS", "EDACS ESK", "Motorola Type II", "MPT-1327" -> "Control";
            //Every repeater of these systems carries the trunking data with the voice
            case "LTR", "LTR-Net", "Passport" -> "Repeater";
            case "P25 Phase 2" -> "Traffic";
            case "YSF", "dPMR" -> "Voice";
            case "TETRA" -> "Trunked";
            case "TETRA DMO" -> "Direct Mode";
            default -> null;
        };
    }
}
