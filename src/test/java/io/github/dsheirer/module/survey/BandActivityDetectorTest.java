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

import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Band activity detector tests with synthetic signals: each signal is a comb of tones with random phases and a
 * triangular spectral shape, in Gaussian noise.
 */
public class BandActivityDetectorTest
{
    private static final double SAMPLE_RATE = 1_000_000.0;
    private static final long CENTER = 851_000_000L;
    private static final int BUFFER = 25_000;

    /**
     * A synthetic signal
     * @param offset from the center in Hertz
     * @param halfWidth of the triangular spectrum in Hertz
     * @param amplitude of the center tone
     * @param onMillis on time of each on/off cycle, or 0 for continuous
     */
    private record Signal(double offset, double halfWidth, double amplitude, long onMillis)
    {
    }

    private static List<BandActivityDetector.DetectedSignal> run(List<Signal> signals, double seconds, double noise)
    {
        Random random = new Random(1234);
        BandActivityDetector detector = new BandActivityDetector(SAMPLE_RATE, CENTER, SAMPLE_RATE * 0.9);

        List<double[]> tones = new ArrayList<>(); //frequency, amplitude, phase, signal index

        for(int s = 0; s < signals.size(); s++)
        {
            Signal signal = signals.get(s);

            for(double f = -signal.halfWidth(); f <= signal.halfWidth(); f += 400.0)
            {
                double amplitude = signal.amplitude() * (1.0 - Math.abs(f) / (signal.halfWidth() + 400.0));
                tones.add(new double[]{signal.offset() + f, amplitude, random.nextDouble() * 2 * Math.PI, s});
            }
        }

        long total = Math.round(seconds * SAMPLE_RATE);
        long sample = 0;

        while(sample < total)
        {
            float[] i = new float[BUFFER];
            float[] q = new float[BUFFER];

            for(int x = 0; x < BUFFER; x++)
            {
                i[x] = (float)(random.nextGaussian() * noise);
                q[x] = (float)(random.nextGaussian() * noise);
            }

            for(double[] tone: tones)
            {
                Signal signal = signals.get((int)tone[3]);
                long millis = Math.round(sample / SAMPLE_RATE * 1000.0);

                if(signal.onMillis() > 0 && (millis / signal.onMillis()) % 2 == 1)
                {
                    continue;
                }

                double step = 2 * Math.PI * tone[0] / SAMPLE_RATE;

                for(int x = 0; x < BUFFER; x++)
                {
                    double phase = tone[2] + step * (sample + x);
                    i[x] += (float)(tone[1] * Math.cos(phase));
                    q[x] += (float)(tone[1] * Math.sin(phase));
                }
            }

            detector.receive(new ComplexSamples(i, q, 0));
            sample += BUFFER;
        }

        assertEquals(Math.round(seconds * 10), detector.getPeriods());
        return detector.getSignals();
    }

    private static BandActivityDetector.DetectedSignal find(List<BandActivityDetector.DetectedSignal> signals,
                                                            double offset)
    {
        for(BandActivityDetector.DetectedSignal signal: signals)
        {
            if(Math.abs(signal.frequency() - (CENTER + offset)) < 1500)
            {
                return signal;
            }
        }

        throw new AssertionError("No signal at offset " + offset + " in " + signals);
    }

    @Test
    void noiseOnlyHasNoSignals()
    {
        assertEquals(List.of(), run(List.of(), 2.0, 0.01));
    }

    @Test
    void findsContinuousAndIntermittentSignals()
    {
        List<BandActivityDetector.DetectedSignal> signals = run(List.of(
            new Signal(100_000, 4000, 0.01, 0),
            new Signal(-300_000, 4000, 0.01, 200)), 2.0, 0.01);

        assertEquals(2, signals.size(), signals.toString());

        BandActivityDetector.DetectedSignal continuous = find(signals, 100_000);
        assertTrue(continuous.dutyCycle() > 0.95, continuous.toString());
        assertTrue(continuous.bandwidth() > 5000 && continuous.bandwidth() < 12000, continuous.toString());
        assertTrue(continuous.peakSnrDb() > 15, continuous.toString());

        BandActivityDetector.DetectedSignal intermittent = find(signals, -300_000);
        assertTrue(intermittent.dutyCycle() > 0.35 && intermittent.dutyCycle() < 0.65, intermittent.toString());
    }

    @Test
    void splitsAdjacentChannels()
    {
        List<BandActivityDetector.DetectedSignal> signals = run(List.of(
            new Signal(250_000, 5000, 0.01, 0),
            new Signal(262_500, 5000, 0.01, 0)), 1.0, 0.01);

        assertEquals(2, signals.size(), signals.toString());
        find(signals, 250_000);
        find(signals, 262_500);
    }

    @Test
    void ignoresSignalsOutsideTheUsableBandwidth()
    {
        List<BandActivityDetector.DetectedSignal> signals = run(List.of(new Signal(480_000, 4000, 0.01, 0)), 1.0,
            0.01);
        assertEquals(List.of(), signals);
    }
}
