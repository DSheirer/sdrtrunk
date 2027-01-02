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
package io.github.dsheirer.gui.spectrum.layer;

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import java.text.DecimalFormat;
import java.util.Set;

/**
 * What hover listening does with a Signal Analyzer snapshot.
 *
 * Hover listening plays a frequency at once with the decoder of its Radio Reference listing, or as narrowband FM when
 * it has none.  The Signal Analyzer runs behind it only when the frequency has no listing, or the listed decoder
 * hasn't decoded the transmission after a short wait.  When the analyzer identifies a protocol that a conventional
 * channel can play, and it isn't the one being played, the temporary channel is replaced with one for that protocol.
 *
 * The analyzer centers on the strongest signal in its 50 kHz channel, which can be a neighbour of the frequency under
 * the mouse, so a result that is centered more than half a 12.5 kHz channel away is not used.
 */
public final class HoverListenAnalysis
{
    /**
     * Scores at which the analyzer's panel says "Identified" and "Possibly"
     */
    public static final double IDENTIFIED_SCORE = 0.8;
    public static final double POSSIBLE_SCORE = 0.5;

    /**
     * A signal centered further than this from the listened frequency is a neighbour: half of a 12.5 kHz channel
     */
    public static final double MAXIMUM_OFFSET_HERTZ = 6_250.0;

    /**
     * Seconds that an analysis runs for one hover
     */
    public static final int DURATION_SECONDS = 20;

    /**
     * Time that the listed decoder has to decode the transmission before the analyzer is started
     */
    public static final long START_DELAY_MILLISECONDS = 1_500;

    /**
     * Protocols that carry their voice on the frequency itself, so a temporary channel for them can be heard.  A
     * trunked control channel (e.g. Motorola Type II, EDACS, MPT-1327) is named on the card but not played.
     */
    private static final Set<String> PLAYABLE = Set.of("P25 Phase 1 C4FM", "P25 Phase 1 LSM", "DMR", "NXDN48",
        "NXDN96", "NXDN Type-D", "dPMR", "YSF");
    private static final String PREFIX = "Signal Analyzer: ";
    private static final DecimalFormat KHZ_FORMAT = new DecimalFormat("0.0");

    private HoverListenAnalysis()
    {
    }

    /**
     * What a snapshot says
     * @param protocol name of the best protocol candidate when it is at least possible, or null
     * @param identified true when the protocol's score is at the analyzer's "Identified" level
     * @param playable true when the protocol is identified and a temporary channel can play it
     * @param offFrequency true when the analyzer centered on a neighbouring signal, so the result is not used
     * @param summary line for the hover card
     */
    public record Result(String protocol, boolean identified, boolean playable, boolean offFrequency, String summary)
    {
    }

    /**
     * Reads a snapshot
     * @param snapshot from the analyzer, or null
     * @return result, or null when there is no snapshot
     */
    public static Result evaluate(AnalysisSnapshot snapshot)
    {
        if(snapshot == null)
        {
            return null;
        }

        if(snapshot.state() == AnalysisState.ERROR)
        {
            return new Result(null, false, false, false, PREFIX + (snapshot.message() != null ?
                snapshot.message() : "couldn't analyze the signal"));
        }

        if(snapshot.occupiedBandwidth() > 0 && Math.abs(snapshot.centerOffset()) > MAXIMUM_OFFSET_HERTZ)
        {
            return new Result(null, false, false, true, PREFIX + "the strongest signal is " +
                KHZ_FORMAT.format(Math.abs(snapshot.centerOffset()) / 1000.0) + " kHz " +
                (snapshot.centerOffset() > 0 ? "above" : "below") + " this frequency - not used");
        }

        CandidateResult best = snapshot.getBestProtocol();

        if(best != null && best.score() >= POSSIBLE_SCORE)
        {
            boolean identified = best.score() >= IDENTIFIED_SCORE;
            boolean playable = identified && PLAYABLE.contains(best.name()) &&
                CandidateFactory.createDecodeConfiguration(best.name()) != null;
            return new Result(best.name(), identified, playable, false, PREFIX + (identified ? "" : "possibly ") +
                best.name() + (best.details() != null ? " · " + best.details() : ""));
        }

        boolean running = snapshot.state() == AnalysisState.ACQUIRING || snapshot.state() == AnalysisState.ANALYZING;

        if(running)
        {
            return new Result(null, false, false, false, PREFIX + "analyzing");
        }

        //Nothing decoded: say what the signal looks like
        HeuristicResult fingerprint = get(snapshot, HeuristicResult.Heuristic.FINGERPRINT);

        if(fingerprint != null && fingerprint.score() >= POSSIBLE_SCORE && fingerprint.value() != null)
        {
            return new Result(null, false, false, false, PREFIX + "not decoded · " +
                Character.toLowerCase(fingerprint.value().charAt(0)) + fingerprint.value().substring(1));
        }

        HeuristicResult voice = get(snapshot, HeuristicResult.Heuristic.VOICE);

        if(voice != null && voice.score() >= POSSIBLE_SCORE)
        {
            boolean am = voice.value() != null && voice.value().startsWith("AM");
            return new Result(null, false, false, false, PREFIX + "analog voice (" + (am ? "AM" : "FM") + ")");
        }

        return new Result(null, false, false, false, PREFIX + (snapshot.occupiedBandwidth() > 0 ?
            "nothing identified" : "no signal found"));
    }

    /**
     * Indicates if a channel with the decode configuration already decodes the analyzer's protocol: the same decoder,
     * and for P25 Phase 1 the same modulation, and for NXDN the same transmission mode.
     * @param current decode configuration of the channel that is playing
     * @param protocol name of the analyzer's protocol candidate
     */
    public static boolean isSameDecoder(DecodeConfiguration current, String protocol)
    {
        DecodeConfiguration identified = CandidateFactory.createDecodeConfiguration(protocol);

        if(current == null || identified == null || current.getDecoderType() != identified.getDecoderType())
        {
            return false;
        }

        if(current instanceof DecodeConfigP25Phase1 a && identified instanceof DecodeConfigP25Phase1 b)
        {
            return a.getModulation() == b.getModulation();
        }

        if(current instanceof DecodeConfigNXDN a && identified instanceof DecodeConfigNXDN b)
        {
            return a.getTransmissionMode() == b.getTransmissionMode();
        }

        return true;
    }

    private static HeuristicResult get(AnalysisSnapshot snapshot, HeuristicResult.Heuristic heuristic)
    {
        for(HeuristicResult result: snapshot.heuristics())
        {
            if(result.heuristic() == heuristic)
            {
                return result;
            }
        }

        return null;
    }
}
