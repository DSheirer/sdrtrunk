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
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies how the signal centerer finds a signal in a channel shaped like the channelizer's: noise passed up to about
 * 15 kHz from the center and rolled off beyond.
 */
public class SignalCentererTest
{
    private static final double SAMPLE_RATE = 50_000;
    private static final int SAMPLES = 200_000;

    /**
     * Low pass windowed sinc filter of the complex samples, like the channel filter
     */
    private static float[][] lowPass(float[] i, float[] q, double cutoff)
    {
        int taps = 127;
        double[] h = new double[taps];
        double fc = cutoff / SAMPLE_RATE;
        double sum = 0;

        for(int x = 0; x < taps; x++)
        {
            int m = x - taps / 2;
            double sinc = m == 0 ? 2 * fc : Math.sin(2 * Math.PI * fc * m) / (Math.PI * m);
            double window = 0.42 - 0.5 * Math.cos(2 * Math.PI * x / (taps - 1)) + 0.08 * Math.cos(4 * Math.PI * x /
                (taps - 1));
            h[x] = sinc * window;
            sum += h[x];
        }

        float[][] out = new float[2][i.length];

        for(int n = 0; n < i.length; n++)
        {
            double re = 0;
            double im = 0;

            for(int k = 0; k < taps; k++)
            {
                int index = n - k;

                if(index >= 0)
                {
                    re += h[k] * i[index];
                    im += h[k] * q[index];
                }
            }

            out[0][n] = (float)(re / sum);
            out[1][n] = (float)(im / sum);
        }

        return out;
    }

    /**
     * Channel samples: the signal and a tone over noise, through the channel filter
     * @param signal I and Q, or null
     * @param signalGain amplitude of the signal
     * @param toneOffset in Hertz, or NaN for no tone
     * @param toneAmplitude of the tone
     */
    private static float[][] channel(float[][] signal, double signalGain, double toneOffset, double toneAmplitude)
    {
        float[][] noise = SyntheticSignal.generate(SyntheticSignal.Type.NOISE, SAMPLE_RATE, 1, 0, 0, SAMPLES, 7);
        float[] i = new float[SAMPLES];
        float[] q = new float[SAMPLES];

        for(int x = 0; x < SAMPLES; x++)
        {
            i[x] = noise[0][x] * 0.01f;
            q[x] = noise[1][x] * 0.01f;

            if(signal != null)
            {
                i[x] += (float)(signal[0][x] * signalGain);
                q[x] += (float)(signal[1][x] * signalGain);
            }

            if(!Double.isNaN(toneOffset))
            {
                double angle = 2 * Math.PI * toneOffset * x / SAMPLE_RATE;
                i[x] += (float)(toneAmplitude * Math.cos(angle));
                q[x] += (float)(toneAmplitude * Math.sin(angle));
            }
        }

        return lowPass(i, q, 15_000);
    }

    private static SignalCenterer.Measurement measure(float[][] samples)
    {
        SignalCenterer centerer = new SignalCenterer(SAMPLE_RATE, SAMPLE_RATE * LiveSignalAnalysis.USABLE_BANDWIDTH_SHARE);

        for(int start = 0; start + 2048 <= SAMPLES; start += 2048)
        {
            float[] i = new float[2048];
            float[] q = new float[2048];
            System.arraycopy(samples[0], start, i, 0, 2048);
            System.arraycopy(samples[1], start, q, 0, 2048);
            centerer.receive(new ComplexSamples(i, q, 0));
        }

        return centerer.measure();
    }

    /**
     * Test: a wide signal, e.g. TETRA, that covers more of the channel than the noise beside it, with a narrow carrier
     * riding on it, is measured as the wide signal.  The narrow carrier isn't taken for the signal, with the wide
     * signal's level taken for the noise floor.
     */
    @Test
    void narrowCarrierOnAWideSignalIsNotTheSignal()
    {
        float[][] tetra = SyntheticSignal.generate(SyntheticSignal.Type.PI4_DQPSK, SAMPLE_RATE, 18_000, -200,
            Double.POSITIVE_INFINITY, SAMPLES, 3);
        SignalCenterer.Measurement measurement = measure(channel(tetra, 0.1, 4_700, 0.1));

        assertTrue(measurement.signalFound());
        assertTrue(measurement.bandwidth() > 16_000 && measurement.bandwidth() < 26_000,
            "Bandwidth: " + measurement.bandwidth());
        assertEquals(-200, measurement.centerOffset(), 1_500, "Center");
    }

    /**
     * Test: a narrow signal on the noise floor is measured as narrow: the channel filter's roll off isn't taken for a
     * noise floor below a signal
     */
    @Test
    void narrowSignalOnNoiseStaysNarrow()
    {
        float[][] dmr = SyntheticSignal.generate(SyntheticSignal.Type.C4FM, SAMPLE_RATE, 4_800, 2_000,
            Double.POSITIVE_INFINITY, SAMPLES, 5);
        SignalCenterer.Measurement measurement = measure(channel(dmr, 0.1, Double.NaN, 0));

        assertTrue(measurement.signalFound());
        assertTrue(measurement.bandwidth() > 6_000 && measurement.bandwidth() < 14_000,
            "Bandwidth: " + measurement.bandwidth());
        assertEquals(2_000, measurement.centerOffset(), 1_000, "Center");
    }

    /**
     * Test: a lone carrier on the noise floor is measured as narrow
     */
    @Test
    void loneCarrierIsNarrow()
    {
        SignalCenterer.Measurement measurement = measure(channel(null, 0, 4_700, 0.1));

        assertTrue(measurement.signalFound());
        assertTrue(measurement.bandwidth() < 2_000, "Bandwidth: " + measurement.bandwidth());
        assertEquals(4_700, measurement.centerOffset(), 300, "Center");
    }
}
