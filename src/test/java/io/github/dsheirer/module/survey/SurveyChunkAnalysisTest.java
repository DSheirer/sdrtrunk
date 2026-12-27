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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

public class SurveyChunkAnalysisTest
{
    /**
     * Test: a capture centered between channels, e.g. on touching TETRA and narrowband carriers, is analyzed again on
     * the 6.25 kHz raster channels within 12.5 kHz, nearest first, skipping the channel at the center
     */
    @Test
    void shiftsAreTheNearbyRasterChannelsNearestFirst()
    {
        //422.679921 MHz: channels 422.68125 (at the center), 422.675, 422.6875, 422.66875
        assertEquals(List.of(-4921L, 7579L, -11171L), SurveyChunkAnalysis.getShifts(422_679_921));
    }

    /**
     * Test: a capture on a channel is analyzed again on the channels either side
     */
    @Test
    void shiftsOfACaptureOnAChannel()
    {
        assertEquals(List.of(-6250L, 6250L, -12500L, 12500L), SurveyChunkAnalysis.getShifts(423_262_500));
        //5 kHz steps below 300 MHz
        assertEquals(List.of(-5000L, 5000L, -10000L, 10000L), SurveyChunkAnalysis.getShifts(155_000_000));
    }
}
