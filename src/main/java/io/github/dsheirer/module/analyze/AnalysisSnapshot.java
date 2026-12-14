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

package io.github.dsheirer.module.analyze;

import java.util.List;

/**
 * Immutable state of a signal analysis, published as the analysis progresses.
 *
 * @param state of the analysis
 * @param elapsedMillis of signal processed, measured by the sample count
 * @param centerOffset in Hertz that the analyzer shifted the signal by to center it, relative to the tuned frequency
 * @param occupiedBandwidth of the signal in Hertz, or 0 when no signal has been found
 * @param snr of the signal in dB, or NaN when no signal has been found
 * @param candidates sorted by score, highest first
 * @param heuristics in display order
 * @param message describing the state, e.g. that no signal was found, or null
 * @param channelFrequency of the signal in Hertz, snapped to the channel raster, or 0 when it isn't known
 */
public record AnalysisSnapshot(AnalysisState state, long elapsedMillis, double centerOffset, double occupiedBandwidth,
                               double snr, List<CandidateResult> candidates, List<HeuristicResult> heuristics,
                               String message, long channelFrequency)
{
    /**
     * Highest scoring protocol candidate, or null when none has scored
     */
    public CandidateResult getBestProtocol()
    {
        for(CandidateResult result: candidates)
        {
            if(result.group() == CandidateGroup.PROTOCOL && result.score() > 0)
            {
                return result;
            }
        }

        return null;
    }
}
