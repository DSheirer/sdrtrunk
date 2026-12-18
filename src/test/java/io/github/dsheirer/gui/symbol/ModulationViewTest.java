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
package io.github.dsheirer.gui.symbol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Modulation view point scaling and histogram, without the JavaFX display.
 */
public class ModulationViewTest
{
    @Test
    public void medianMagnitudeSkipsMissingSamples()
    {
        float[] i = {2.0f, Float.NaN, 0.0f, 0.0f, Float.POSITIVE_INFINITY, 3.0f, 99.0f};
        float[] q = {0.0f, 1.0f, 4.0f, 0.0f, 0.0f, 4.0f, 0.0f};
        //Magnitudes 2, -, 4, -, -, 5 and 99
        assertEquals(4.0, ModulationView.getMedianMagnitude(i, q, 6), 1e-9);
        assertEquals(4.5, ModulationView.getMedianMagnitude(i, q, 7), 1e-9);
        assertTrue(Double.isNaN(ModulationView.getMedianMagnitude(new float[]{Float.NaN, 0.0f},
                new float[]{0.0f, 0.0f}, 2)));
        assertTrue(Double.isNaN(ModulationView.getMedianMagnitude(i, q, 0)));
    }

    @Test
    public void pointsAreClippedToTheRadiusKeepingTheirPhase()
    {
        double[] clipped = new double[2];
        //Inside the radius: unchanged
        ModulationView.clip(3.0, -4.0, 10.0, clipped);
        assertArrayEquals(new double[]{3.0, -4.0}, clipped, 1e-12);
        //Beyond the radius on a diagonal: on the circle, not at the corner of a box
        ModulationView.clip(30.0, -40.0, 10.0, clipped);
        assertArrayEquals(new double[]{6.0, -8.0}, clipped, 1e-12);
        assertEquals(10.0, Math.hypot(clipped[0], clipped[1]), 1e-12);
    }

    @Test
    public void histogramSkipsValuesOutsideTheRange()
    {
        float[] values = {-2700f, -1800f, -600f, -599f, 600f, 1800f, 2699f, 2700f, Float.NaN};
        //Four bins of 1350 Hz from -2700 to 2700
        assertArrayEquals(new int[]{2, 2, 1, 2}, ModulationView.histogram(values, values.length, -2700, 2700, 4));
        assertArrayEquals(new int[]{1, 0, 0, 0}, ModulationView.histogram(values, 1, -2700, 2700, 4));
    }
}
