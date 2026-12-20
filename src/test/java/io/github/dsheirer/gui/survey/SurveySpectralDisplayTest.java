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

package io.github.dsheirer.gui.survey;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.gui.spectrum.SpectralDisplayModel;
import org.junit.jupiter.api.Test;

public class SurveySpectralDisplayTest
{
    /**
     * Test: a selected signal is zoomed to the deepest level where the display spans at least six times its width
     */
    @Test
    void zoomShowsTheSignalWithSomeSpectrumAroundIt()
    {
        //2.4 MHz: 12.5 kHz needs 75 kHz, 32x; TETRA's 25 kHz needs 150 kHz, 16x; NXDN48's 6.25 kHz needs 37.5 kHz, 64x
        assertEquals(5, SurveySpectralDisplay.getZoomLevel(2_400_000, 12_500));
        assertEquals(4, SurveySpectralDisplay.getZoomLevel(2_400_000, 25_000));
        assertEquals(6, SurveySpectralDisplay.getZoomLevel(2_400_000, 6_250));
        //A narrower or unmeasured signal is zoomed to as if it were 6.25 kHz wide
        assertEquals(6, SurveySpectralDisplay.getZoomLevel(2_400_000, 900));
        assertEquals(6, SurveySpectralDisplay.getZoomLevel(2_400_000, 0));
        //A narrow channel recording isn't zoomed past the deepest level
        assertEquals(1, SurveySpectralDisplay.getZoomLevel(250_000, 12_500));
        assertEquals(SpectralDisplayModel.MAX_ZOOM, SurveySpectralDisplay.getZoomLevel(100_000_000, 6_250));
        //A signal wider than the display's share shows the full bandwidth
        assertEquals(SpectralDisplayModel.MIN_ZOOM, SurveySpectralDisplay.getZoomLevel(250_000, 200_000));
    }
}
