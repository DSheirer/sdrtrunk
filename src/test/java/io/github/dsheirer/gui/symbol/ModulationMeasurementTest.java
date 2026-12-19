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

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Modulation measurements from known deviations
 */
public class ModulationMeasurementTest
{
    private static final byte[] LEVELS = {-3, -1, 1, 3};

    /**
     * Deviations at each symbol instant: frequency error plus the level times a third of the symbol deviation, plus
     * Gaussian noise.
     */
    private static float[] deviations(byte[] levels, double frequencyError, double symbolDeviation, double noise,
                                      long seed)
    {
        Random random = new Random(seed);
        float[] deviations = new float[levels.length];

        for(int x = 0; x < levels.length; x++)
        {
            deviations[x] = (float)(frequencyError + levels[x] * symbolDeviation / 3.0 + noise * random.nextGaussian());
        }

        return deviations;
    }

    private static byte[] levels(int count, long seed)
    {
        Random random = new Random(seed);
        byte[] levels = new byte[count];

        for(int x = 0; x < count; x++)
        {
            levels[x] = LEVELS[random.nextInt(4)];
        }

        return levels;
    }

    @Test
    public void frequencyErrorDeviationAndFidelity()
    {
        byte[] levels = levels(2000, 1);
        //P25 at 1795 Hz with a 120 Hz carrier offset, and 18 Hz RMS of noise: 1% of the symbol deviation
        float[] deviations = deviations(levels, 120.0, 1795.0, 17.95, 2);
        ModulationMeasurement.Result result = ModulationMeasurement.measure(deviations, levels, levels.length);
        assertEquals(120.0, result.frequencyError(), 1.5);
        assertEquals(1795.0, result.symbolDeviation(), 2.0);
        assertEquals(1.0, result.fidelity(), 0.05);
        assertEquals(2000, result.count());
    }

    @Test
    public void exactDeviationsHaveNoFidelityError()
    {
        byte[] levels = levels(500, 3);
        float[] deviations = deviations(levels, -40.0, 2250.0, 0.0, 4);
        ModulationMeasurement.Result result = ModulationMeasurement.measure(deviations, levels, levels.length);
        assertEquals(-40.0, result.frequencyError(), 1e-2);
        assertEquals(2250.0, result.symbolDeviation(), 1e-2);
        assertEquals(0.0, result.fidelity(), 1e-3);
    }

    @Test
    public void missingDeviationsAreSkipped()
    {
        byte[] levels = levels(500, 5);
        float[] deviations = deviations(levels, 10.0, 1800.0, 0.0, 6);

        for(int x = 0; x < deviations.length; x += 3)
        {
            deviations[x] = Float.NaN;
        }

        ModulationMeasurement.Result result = ModulationMeasurement.measure(deviations, levels, levels.length);
        assertEquals(10.0, result.frequencyError(), 1e-2);
        assertEquals(1800.0, result.symbolDeviation(), 1e-2);
        assertEquals(333, result.count());
    }

    @Test
    public void tooFewSymbolsMeasureNothing()
    {
        byte[] levels = levels(10, 7);
        ModulationMeasurement.Result result = ModulationMeasurement.measure(deviations(levels, 0, 1800, 0, 8), levels,
                levels.length);
        assertTrue(Double.isNaN(result.symbolDeviation()));
        //A single level can't separate the frequency error from the deviation
        byte[] same = new byte[100];
        java.util.Arrays.fill(same, (byte)3);
        assertTrue(Double.isNaN(ModulationMeasurement.measure(deviations(same, 0, 1800, 0, 9), same, 100)
                .symbolDeviation()));
    }

    @Test
    public void levelsOfDecidedSymbols()
    {
        assertEquals(1, ModulationMeasurement.level((float)(Math.PI / 4)));
        assertEquals(3, ModulationMeasurement.level((float)(3 * Math.PI / 4)));
        assertEquals(-1, ModulationMeasurement.level((float)(-Math.PI / 4 + 0.3)));
        assertEquals(-3, ModulationMeasurement.level((float)(-Math.PI)));
    }

    @Test
    public void magnitudeError()
    {
        float[] magnitudes = new float[1000];

        for(int x = 0; x < magnitudes.length; x++)
        {
            //Alternating 10% above and below the mean, at any scale
            magnitudes[x] = x % 2 == 0 ? 2.2f : 1.8f;
        }

        assertEquals(10.0, ModulationMeasurement.magnitudeError(magnitudes, magnitudes.length), 1e-3);
        magnitudes[0] = Float.NaN;
        magnitudes[1] = Float.NaN;
        assertEquals(10.0, ModulationMeasurement.magnitudeError(magnitudes, magnitudes.length), 1e-3,
                "Missing magnitudes skipped");
        java.util.Arrays.fill(magnitudes, 0.5f);
        assertEquals(0.0, ModulationMeasurement.magnitudeError(magnitudes, magnitudes.length), 1e-6, "Steady");
        assertTrue(Double.isNaN(ModulationMeasurement.magnitudeError(magnitudes, 5)), "Too few");
    }

    @Test
    public void errorVectorMagnitude()
    {
        int count = 800;
        float[] i = new float[count];
        float[] q = new float[count];

        for(int x = 0; x < count; x++)
        {
            double angle = x * Math.PI / 4;
            i[x] = (float)(5.0 * Math.cos(angle));
            q[x] = (float)(5.0 * Math.sin(angle));
        }

        assertEquals(0.0, ModulationMeasurement.evm(i, q, count), 1e-4, "Ideal positions at any magnitude");

        //Rotating every point by 0.05 radians: the error vector is 2 sin(0.025) ~ 5% of the magnitude
        for(int x = 0; x < count; x++)
        {
            double angle = x * Math.PI / 4 + 0.05;
            i[x] = (float)Math.cos(angle);
            q[x] = (float)Math.sin(angle);
        }

        assertEquals(200.0 * Math.sin(0.025), ModulationMeasurement.evm(i, q, count), 1e-3);
        i[0] = Float.NaN;
        assertEquals(200.0 * Math.sin(0.025), ModulationMeasurement.evm(i, q, count), 1e-3, "Missing samples skipped");
    }
}
