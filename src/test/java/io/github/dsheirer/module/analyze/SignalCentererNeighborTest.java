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

import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Centering on a signal beside a stronger signal on the adjacent channel
 */
public class SignalCentererNeighborTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final double USABLE = 40000.0;
    private static final double NEIGHBOR = 12500.0;

    /**
     * Noise with two 9 kHz wide signals: one at the center, and one at the neighbor offset
     */
    private static ComplexSamples samples(double centerAmplitude, double neighborAmplitude)
    {
        Random random = new Random(1);
        int length = 50000;
        float[] i = new float[length];
        float[] q = new float[length];

        for(int x = 0; x < length; x++)
        {
            i[x] = (float)(random.nextGaussian() * 0.01);
            q[x] = (float)(random.nextGaussian() * 0.01);
        }

        add(i, q, 0.0, centerAmplitude, random);
        add(i, q, NEIGHBOR, neighborAmplitude, random);
        return new ComplexSamples(i, q, 0);
    }

    private static void add(float[] i, float[] q, double offset, double amplitude, Random random)
    {
        for(double tone = -4500.0; tone <= 4500.0; tone += 50.0)
        {
            double phase = random.nextDouble() * 2.0 * Math.PI;
            double radians = 2.0 * Math.PI * (offset + tone) / SAMPLE_RATE;

            for(int x = 0; x < i.length; x++)
            {
                i[x] += (float)(amplitude * Math.cos(phase + radians * x));
                q[x] += (float)(amplitude * Math.sin(phase + radians * x));
            }
        }
    }

    private static SignalCenterer.Measurement measure(ComplexSamples samples, double searchLimit)
    {
        SignalCenterer centerer = new SignalCenterer(SAMPLE_RATE, USABLE, searchLimit);
        centerer.receive(samples);
        return centerer.measure();
    }

    @Test
    void limitKeepsAStrongerNeighborOut()
    {
        ComplexSamples samples = samples(0.01, 0.03);
        assertEquals(NEIGHBOR, measure(samples, 0.0).centerOffset(), 500.0, "no limit: the stronger signal");

        SignalCenterer.Measurement limited = measure(samples, NEIGHBOR / 2.0);
        assertTrue(limited.signalFound());
        assertEquals(0.0, limited.centerOffset(), 500.0);
        assertEquals(9000.0, limited.bandwidth(), 1000.0);
    }

    @Test
    void neighborAloneIsNotTheSignal()
    {
        assertFalse(measure(samples(0.0, 0.03), NEIGHBOR / 2.0).signalFound());
    }

    @Test
    void analyzerReportsTheChannelItWasAskedFor()
    {
        SignalAnalyzer analyzer = new SignalAnalyzer(SAMPLE_RATE, USABLE, NEIGHBOR / 2.0);
        analyzer.setFrequency(852_962_500);
        analyzer.receive(samples(0.01, 0.03));
        analyzer.complete();
        assertEquals(852_962_500, analyzer.getSnapshot().channelFrequency());
    }
}
