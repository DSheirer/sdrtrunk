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
     * @param flat spectrum, like a TETRA carrier's, instead of triangular
     * @param once true for a single burst at the start, on for onMillis, instead of on/off cycles
     */
    private record Signal(double offset, double halfWidth, double amplitude, long onMillis, boolean flat, boolean once)
    {
        Signal(double offset, double halfWidth, double amplitude, long onMillis, boolean flat)
        {
            this(offset, halfWidth, amplitude, onMillis, flat, false);
        }

        Signal(double offset, double halfWidth, double amplitude, long onMillis)
        {
            this(offset, halfWidth, amplitude, onMillis, false, false);
        }

        /**
         * Indicates if the signal is off at the time
         */
        boolean isOff(long millis)
        {
            if(onMillis <= 0)
            {
                return false;
            }

            return once ? millis >= onMillis : (millis / onMillis) % 2 == 1;
        }
    }

    private static List<BandActivityDetector.DetectedSignal> run(List<Signal> signals, double seconds, double noise)
    {
        return detect(signals, seconds, noise).getSignals();
    }

    private static BandActivityDetector detect(List<Signal> signals, double seconds, double noise)
    {
        Random random = new Random(1234);
        BandActivityDetector detector = new BandActivityDetector(SAMPLE_RATE, CENTER, SAMPLE_RATE * 0.9);

        List<double[]> tones = new ArrayList<>(); //frequency, amplitude, phase, signal index

        for(int s = 0; s < signals.size(); s++)
        {
            Signal signal = signals.get(s);

            for(double f = -signal.halfWidth(); !signal.flat() && f <= signal.halfWidth(); f += 400.0)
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

                if(signal.isOff(millis))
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

            for(Signal signal: signals)
            {
                if(signal.flat())
                {
                    addFlat(i, q, signal, random);
                }
            }

            detector.receive(new ComplexSamples(i, q, 0));
            sample += BUFFER;
        }

        assertEquals(Math.round(seconds * 10), detector.getPeriods());
        return detector;
    }

    /**
     * Adds a flat signal: Gaussian noise filtered to the signal's width, a windowed-sinc filter shifted to its offset,
     * whose spectrum is level across its width like a TETRA carrier's
     */
    private static void addFlat(float[] i, float[] q, Signal signal, Random random)
    {
        int taps = 255;
        int half = taps / 2;
        double cutoff = signal.halfWidth() / SAMPLE_RATE;
        double[] hi = new double[taps];
        double[] hq = new double[taps];

        for(int n = 0; n < taps; n++)
        {
            int k = n - half;
            double sinc = k == 0 ? 2 * cutoff : Math.sin(2 * Math.PI * cutoff * k) / (Math.PI * k);
            double window = 0.42 - 0.5 * Math.cos(2 * Math.PI * n / (taps - 1)) + 0.08 * Math.cos(4 * Math.PI * n / (taps - 1));
            double phase = -2 * Math.PI * signal.offset() / SAMPLE_RATE * k; //Negative: the sum below correlates
            hi[n] = sinc * window * Math.cos(phase);
            hq[n] = sinc * window * Math.sin(phase);
        }

        //Scaled so that the noise's density matches a tone of the signal's amplitude every 400 Hz, as the other signals
        double gain = signal.amplitude() * Math.sqrt(SAMPLE_RATE / 400.0 / 2.0);
        double[] ni = new double[i.length + taps];
        double[] nq = new double[i.length + taps];

        for(int x = 0; x < ni.length; x++)
        {
            ni[x] = random.nextGaussian() * gain;
            nq[x] = random.nextGaussian() * gain;
        }

        for(int x = 0; x < i.length; x++)
        {
            double sumI = 0;
            double sumQ = 0;

            for(int n = 0; n < taps; n++)
            {
                double si = ni[x + n];
                double sq = nq[x + n];
                sumI += si * hi[n] - sq * hq[n];
                sumQ += si * hq[n] + sq * hi[n];
            }

            i[x] += (float)sumI;
            q[x] += (float)sumQ;
        }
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

    /**
     * Test: a weak burst beside a strong continuous carrier, e.g. a control channel 30 dB stronger, is only on while
     * the carrier is on, but it isn't keyed with the carrier: it's a signal, not an artifact
     */
    @Test
    void burstBesideStrongCarrierIsKept()
    {
        List<BandActivityDetector.DetectedSignal> signals = run(List.of(
            new Signal(100_000, 4000, 1.0, 0),
            new Signal(-100_000, 4000, 0.03, 500, false, true)), 3.0, 0.01);

        BandActivityDetector.DetectedSignal carrier = find(signals, 100_000);
        BandActivityDetector.DetectedSignal burst = find(signals, -100_000);
        assertTrue(carrier.peakSnrDb() >= burst.peakSnrDb() + 25, signals.toString());
        assertTrue(burst.dutyCycle() < 0.25, burst.toString());
    }

    /**
     * Test: a weak signal keyed with a strong carrier 30 dB stronger, on whenever the carrier is, e.g. a spur, is an
     * artifact, whether the carrier is continuous or keys up and down
     */
    @Test
    void spurKeyedWithStrongCarrierIsDropped()
    {
        List<BandActivityDetector.DetectedSignal> continuous = run(List.of(
            new Signal(100_000, 4000, 1.0, 0),
            new Signal(-100_000, 4000, 0.03, 0)), 2.0, 0.01);
        assertEquals(1, continuous.size(), continuous.toString());
        find(continuous, 100_000);

        List<BandActivityDetector.DetectedSignal> keyed = run(List.of(
            new Signal(100_000, 4000, 1.0, 300),
            new Signal(-100_000, 4000, 0.03, 300)), 2.0, 0.01);
        assertEquals(1, keyed.size(), keyed.toString());
        find(keyed, 100_000);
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

    /**
     * Test: a narrowband signal between two flat, TETRA-like carriers that touch it has no valley to split the region
     * at.  Once the carriers are known, the detector finds it beside them.
     */
    @Test
    void findsASignalBesideKnownSignals()
    {
        BandActivityDetector detector = detect(List.of(
            new Signal(0, 11_000, 0.01, 0, true),
            new Signal(12_500, 2000, 0.02, 0),
            new Signal(25_000, 11_000, 0.01, 0, true)), 1.0, 0.002);
        List<BandActivityDetector.DetectedSignal> signals = detector.getSignals();
        BandActivityDetector.DetectedSignal region = find(signals, 12_500);
        assertTrue(region.bandwidth() > 40_000, "The carriers and the narrowband signal are one region: " + signals);

        List<long[]> known = List.of(new long[]{CENTER - 9000, CENTER + 9000},
            new long[]{CENTER + 16_000, CENTER + 34_000});
        List<BandActivityDetector.DetectedSignal> residuals = detector.getResiduals(region, known);
        assertEquals(1, residuals.size(), residuals.toString());
        find(residuals, 12_500);

        assertEquals(List.of(), detector.getResiduals(region, List.of()), "Nothing is known");
    }

    /**
     * Test: the skirts of a known flat carrier, beyond its known range, aren't a signal beside it
     */
    @Test
    void knownSignalSkirtsAreNotResiduals()
    {
        BandActivityDetector detector = detect(List.of(new Signal(0, 11_000, 0.01, 0, true)), 1.0, 0.002);
        BandActivityDetector.DetectedSignal carrier = find(detector.getSignals(), 0);
        assertEquals(List.of(), detector.getResiduals(carrier, List.<long[]>of(new long[]{CENTER - 9000,
            CENTER + 9000})));
    }

    @Test
    void ignoresSignalsOutsideTheUsableBandwidth()
    {
        List<BandActivityDetector.DetectedSignal> signals = run(List.of(new Signal(480_000, 4000, 0.01, 0)), 1.0,
            0.01);
        assertEquals(List.of(), signals);
    }
}
