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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.module.analyze.PowerLineDetector.Pattern;
import io.github.dsheirer.module.analyze.SyntheticSignal.Type;
import org.junit.jupiter.api.Test;

/**
 * Power line patterns of synthetic signals: 3 seconds at 4800 baud with a 137.3 Hz carrier offset
 */
public class PowerLineDetectorTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final int BLOCK = 4096;
    private static final double BAUD = 4800.0;
    private static final double OFFSET = 137.3;

    private static PowerLineDetector.Classification classify(Type type, double snr, long seed)
    {
        int samples = (int)(SAMPLE_RATE * 3.0);
        float[][] signal = SyntheticSignal.generate(type, SAMPLE_RATE, BAUD, OFFSET, snr, samples, seed);
        double bandwidth = type == Type.C4FM || type == Type.FSK2 ? 9000.0 : BAUD * 1.35;
        float[] taps = FilterFactory.getLowPass(SAMPLE_RATE, (long)(bandwidth / 2.0 * 1.15 + 300.0), 63,
            WindowType.BLACKMAN);
        float[] i = filter(signal[0], taps);
        float[] q = filter(signal[1], taps);
        PowerLineDetector detector = new PowerLineDetector(SAMPLE_RATE, BLOCK, 0.001);
        float[] blockI = new float[BLOCK];
        float[] blockQ = new float[BLOCK];

        for(int start = 0; start + BLOCK <= samples; start += BLOCK)
        {
            System.arraycopy(i, start, blockI, 0, BLOCK);
            System.arraycopy(q, start, blockQ, 0, BLOCK);
            detector.process(blockI, blockQ);
        }

        return detector.detect(BAUD).classify();
    }

    private static float[] filter(float[] samples, float[] taps)
    {
        float[] out = new float[samples.length];

        for(int x = 0; x < samples.length; x++)
        {
            double sum = 0.0;

            for(int t = 0; t < taps.length && t <= x; t++)
            {
                sum += taps[t] * samples[x - t];
            }

            out[x] = (float)sum;
        }

        return out;
    }

    private static void assertPattern(Type type, double snr, Pattern expected, double tolerance)
    {
        PowerLineDetector.Classification classification = classify(type, snr, 1);
        assertEquals(expected, classification.pattern(), type + " at " + snr + " dB");
        assertTrue(Math.abs(classification.carrierOffset() - OFFSET) <= tolerance, type + " at " + snr +
            " dB carrier offset " + classification.carrierOffset());
    }

    @Test
    public void patternsAt20dB()
    {
        assertPattern(Type.BPSK, 20.0, Pattern.BPSK, 0.5);
        assertPattern(Type.QPSK, 20.0, Pattern.QPSK, 0.5);
        assertPattern(Type.PSK8, 20.0, Pattern.PSK8, 0.5);
        assertPattern(Type.PI4_DQPSK, 20.0, Pattern.PI4_QPSK, 0.5);
        assertPattern(Type.OQPSK, 20.0, Pattern.QPSK, 0.5);
        assertPattern(Type.MSK, 20.0, Pattern.MSK, 1.0);
        assertPattern(Type.FSK2, 20.0, Pattern.FSK_TONES, 2.0);
        assertPattern(Type.C4FM, 20.0, Pattern.PI4_QPSK, 0.5);
    }

    @Test
    public void patternsAtLowSnr()
    {
        assertPattern(Type.BPSK, 0.0, Pattern.BPSK, 0.5);
        assertPattern(Type.QPSK, 5.0, Pattern.QPSK, 0.5);
        assertPattern(Type.PI4_DQPSK, 5.0, Pattern.PI4_QPSK, 0.5);
        assertPattern(Type.MSK, 0.0, Pattern.MSK, 1.0);
        assertPattern(Type.PSK8, 10.0, Pattern.PSK8, 0.5);
    }

    @Test
    public void noiseHasNoLines()
    {
        for(long seed = 1; seed <= 10; seed++)
        {
            assertEquals(Pattern.NONE, classify(Type.NOISE, 0.0, seed).pattern(), "noise seed " + seed);
        }
    }

    @Test
    public void gammaTail()
    {
        //One exponential: exp(-t)
        assertEquals(Math.exp(-2.0), PowerLineDetector.gammaTail(1, 2.0), 1E-12);
        //Two: exp(-2t)(1 + 2t)
        assertEquals(Math.exp(-3.0) * 4.0, PowerLineDetector.gammaTail(2, 1.5), 1E-12);
    }
}
