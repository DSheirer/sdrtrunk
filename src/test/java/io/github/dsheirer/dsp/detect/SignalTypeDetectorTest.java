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
package io.github.dsheirer.dsp.detect;

import io.github.dsheirer.dsp.detect.SignalTypeDetector.SignalType;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Recognising P25, DMR and NXDN from their frame synchronization patterns, on generated signals.
 * The detector was also run over baseband recordings of each (see its class comment); those aren't in the repository.
 */
public class SignalTypeDetectorTest
{
    private static final long P25 = 0x5575F5FF77FFL;
    private static final long DMR_BASE_DATA = 0xDFF57D75DF5DL;
    private static final long DMR_MOBILE_VOICE = 0x7F7D5DD57DFDL;
    private static final long NXDN = 0xCDF59L;

    private static int[] dibits(long value, int bits)
    {
        int[] symbols = new int[bits / 2];

        for(int x = 0; x < symbols.length; x++)
        {
            int dibit = (int)((value >> (bits - 2 - 2 * x)) & 0x3);
            symbols[x] = dibit == 1 ? 3 : dibit == 0 ? 1 : dibit == 2 ? -1 : -3;
        }

        return symbols;
    }

    /**
     * Symbols of frames that each start (after the offset) with the pattern and are filled with random symbols
     */
    private static int[] frames(int[] pattern, int frameSymbols, int patternOffset, int frameCount, Random random)
    {
        int[] symbols = new int[frameSymbols * frameCount];

        for(int x = 0; x < symbols.length; x++)
        {
            symbols[x] = new int[]{-3, -1, 1, 3}[random.nextInt(4)];
        }

        for(int frame = 0; frame < frameCount; frame++)
        {
            System.arraycopy(pattern, 0, symbols, frame * frameSymbols + patternOffset, pattern.length);
        }

        return symbols;
    }

    /**
     * Complex samples of a four level FSK signal with noise.
     * @param symbols of -3, -1, +1 and +3
     * @param symbolRate in symbols a second
     * @param outerDeviation of the +3 symbol in Hertz
     * @param noise standard deviation relative to a signal amplitude of 1
     * @return i and q
     */
    private static float[][] modulate(int[] symbols, int symbolRate, double outerDeviation, double sampleRate,
                                      double noise, Random random)
    {
        int length = (int)(symbols.length * sampleRate / symbolRate);
        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0;
        double smoothed = 0;

        for(int x = 0; x < length; x++)
        {
            int symbol = symbols[Math.min(symbols.length - 1, (int)(x * symbolRate / sampleRate))];
            //A single pole stands in for the transmitter's shaping filter
            smoothed += (symbol - smoothed) * Math.min(1.0, 4.0 * symbolRate / sampleRate);
            phase += 2.0 * Math.PI * (smoothed / 3.0 * outerDeviation) / sampleRate;
            i[x] = (float)(Math.cos(phase) + noise * random.nextGaussian());
            q[x] = (float)(Math.sin(phase) + noise * random.nextGaussian());
        }

        return new float[][]{i, q};
    }

    /**
     * Types reported while the samples are processed in 20 ms buffers, with the time of the first
     */
    private static List<SignalType> detect(float[][] samples, double sampleRate, double[] firstSeconds)
    {
        SignalTypeDetector detector = new SignalTypeDetector(sampleRate);
        List<SignalType> types = new ArrayList<>();
        int buffer = (int)(sampleRate / 50);

        for(int start = 0; start + buffer <= samples[0].length; start += buffer)
        {
            float[] i = new float[buffer];
            float[] q = new float[buffer];
            System.arraycopy(samples[0], start, i, 0, buffer);
            System.arraycopy(samples[1], start, q, 0, buffer);
            SignalType type = detector.process(i, q);

            if(type != null)
            {
                if(types.isEmpty() && firstSeconds != null)
                {
                    firstSeconds[0] = (start + buffer) / sampleRate;
                }

                types.add(type);
            }
        }

        return types;
    }

    private static void assertOnly(SignalType expected, List<SignalType> types)
    {
        assertFalse(types.isEmpty(), "nothing recognised, expected " + expected);

        for(SignalType type: types)
        {
            assertEquals(expected, type);
        }
    }

    @Test
    public void recognisesP25VoiceWithinASecond()
    {
        for(double sampleRate: new double[]{25_000, 50_000})
        {
            Random random = new Random(1);
            //Voice frames: a pattern every 864 symbols (180 ms)
            float[][] samples = modulate(frames(dibits(P25, 48), 864, 0, 12, random), 4800, 1800, sampleRate, 0.1, random);
            double[] first = new double[1];
            assertOnly(SignalType.P25_PHASE1, detect(samples, sampleRate, first));
            assertTrue(first[0] <= 1.0, "first recognised at " + first[0] + " s at " + sampleRate);
        }
    }

    @Test
    public void recognisesDmrFromARepeaterAndFromARadio()
    {
        Random random = new Random(2);
        //Bursts of 144 symbols (30 ms) with the pattern in the middle
        float[][] repeater = modulate(frames(dibits(DMR_BASE_DATA, 48), 144, 54, 40, random), 4800, 1944, 25_000, 0.1,
            random);
        double[] first = new double[1];
        assertOnly(SignalType.DMR, detect(repeater, 25_000, first));
        assertTrue(first[0] <= 0.6, "first recognised at " + first[0] + " s");

        //A radio transmitting voice directly: the pattern in every sixth burst of its slot (360 ms)
        float[][] radio = modulate(frames(dibits(DMR_MOBILE_VOICE, 48), 1728, 54, 6, random), 4800, 1944, 25_000, 0.1,
            random);
        assertOnly(SignalType.DMR, detect(radio, 25_000, null));
    }

    @Test
    public void recognisesBothNxdnRates()
    {
        Random random = new Random(3);
        //Frames of 192 symbols starting with the 10 symbol pattern
        float[][] fast = modulate(frames(dibits(NXDN, 20), 192, 0, 60, random), 4800, 2400, 25_000, 0.1, random);
        assertOnly(SignalType.NXDN_9600, detect(fast, 25_000, null));

        float[][] slow = modulate(frames(dibits(NXDN, 20), 192, 0, 30, random), 2400, 1050, 25_000, 0.1, random);
        assertOnly(SignalType.NXDN_4800, detect(slow, 25_000, null));
    }

    @Test
    public void recognisesAWeakSignal()
    {
        Random random = new Random(4);
        //About 11 dB signal to noise in the 25 kHz of samples
        float[][] samples = modulate(frames(dibits(DMR_BASE_DATA, 48), 144, 54, 60, random), 4800, 1944, 25_000, 0.2,
            random);
        assertOnly(SignalType.DMR, detect(samples, 25_000, null));
    }

    @Test
    public void noiseAnalogVoiceAndCarriersAreNotDigital()
    {
        Random random = new Random(5);
        int length = 25_000 * 20;

        //Noise alone
        float[][] noise = new float[2][length];

        for(int x = 0; x < length; x++)
        {
            noise[0][x] = (float)random.nextGaussian();
            noise[1][x] = (float)random.nextGaussian();
        }

        assertTrue(detect(noise, 25_000, null).isEmpty());

        //FM with a wandering voice-band tone and a 123 Hz squelch tone
        float[][] voice = new float[2][length];
        double phase = 0, audioPhase = 0, tonePhase = 0;

        for(int x = 0; x < length; x++)
        {
            double pitch = 400 + 1800 * (0.5 + 0.5 * Math.sin(2 * Math.PI * 1.7 * x / 25_000.0));
            audioPhase += 2 * Math.PI * pitch / 25_000.0;
            tonePhase += 2 * Math.PI * 123.0 / 25_000.0;
            phase += 2 * Math.PI * (1800 * Math.sin(audioPhase) + 500 * Math.sin(tonePhase)) / 25_000.0;
            voice[0][x] = (float)(Math.cos(phase) + 0.05 * random.nextGaussian());
            voice[1][x] = (float)(Math.sin(phase) + 0.05 * random.nextGaussian());
        }

        assertTrue(detect(voice, 25_000, null).isEmpty());

        //Three steady carriers a little above the noise, as on Bridgton Fire (Denmark, 2026-11-29)
        float[][] carriers = new float[2][length];

        for(int x = 0; x < length; x++)
        {
            double t = x / 25_000.0;
            carriers[0][x] = (float)(random.nextGaussian() + 0.8 * Math.cos(2 * Math.PI * 1220 * t) +
                0.6 * Math.cos(2 * Math.PI * 15 * t) + 0.4 * Math.cos(2 * Math.PI * 760 * t));
            carriers[1][x] = (float)(random.nextGaussian() + 0.8 * Math.sin(2 * Math.PI * 1220 * t) +
                0.6 * Math.sin(2 * Math.PI * 15 * t) + 0.4 * Math.sin(2 * Math.PI * 760 * t));
        }

        assertTrue(detect(carriers, 25_000, null).isEmpty());
    }

    @Test
    public void aStrayBurstOrTwoIsNotATransmission()
    {
        //Two DMR bursts, then noise: another user of the frequency keying up briefly
        Random random = new Random(6);
        float[][] bursts = modulate(frames(dibits(DMR_BASE_DATA, 48), 144, 54, 2, random), 4800, 1944, 25_000, 0.1,
            random);
        int length = 25_000 * 3;
        float[][] samples = new float[2][length];

        for(int x = 0; x < length; x++)
        {
            boolean burst = x >= 25_000 && x - 25_000 < bursts[0].length;
            samples[0][x] = burst ? bursts[0][x - 25_000] : (float)random.nextGaussian();
            samples[1][x] = burst ? bursts[1][x - 25_000] : (float)random.nextGaussian();
        }

        assertTrue(detect(samples, 25_000, null).isEmpty());
    }

    @Test
    public void matchesHaveToBeWholeFramesApart()
    {
        //Positions in tenths of a symbol
        assertTrue(SignalTypeDetector.isRecognised(new ArrayList<>(List.of(100, 1540, 2980)), 144, 3));
        assertTrue(SignalTypeDetector.isRecognised(new ArrayList<>(List.of(100, 1542, 4419)), 144, 3), "timing jitter");
        assertFalse(SignalTypeDetector.isRecognised(new ArrayList<>(List.of(100, 1540)), 144, 3), "only two");
        assertFalse(SignalTypeDetector.isRecognised(new ArrayList<>(List.of(100, 1200, 2511)), 144, 3), "not frames apart");
        assertFalse(SignalTypeDetector.isRecognised(new ArrayList<>(List.of(100, 1545, 2990)), 144, 3), "half a symbol off");
    }

    @Test
    public void theProbeReportsOnlyASignalTheChannelIsNotDecoding()
    {
        Random random = new Random(7);
        float[][] dmr = modulate(frames(dibits(DMR_BASE_DATA, 48), 144, 54, 60, random), 4800, 1944, 25_000, 0.1,
            random);

        for(boolean expected: new boolean[]{true, false})
        {
            List<SignalType> reported = new ArrayList<>();
            SignalTypeProbe probe = new SignalTypeProbe(25_000,
                expected ? java.util.Set.of(SignalType.DMR) : java.util.Set.of(SignalType.P25_PHASE1), reported::add);
            int buffer = 500;

            for(int start = 0; start + buffer <= dmr[0].length; start += buffer)
            {
                float[] i = new float[buffer];
                float[] q = new float[buffer];
                System.arraycopy(dmr[0], start, i, 0, buffer);
                System.arraycopy(dmr[1], start, q, 0, buffer);
                probe.getComplexSamplesListener().receive(new io.github.dsheirer.sample.complex.ComplexSamples(i, q, 0));
            }

            if(expected)
            {
                assertTrue(reported.isEmpty(), "a DMR channel isn't told about DMR");
            }
            else
            {
                assertEquals(List.of(SignalType.DMR), reported, "a P25 channel is told once");
            }
        }
    }
}
