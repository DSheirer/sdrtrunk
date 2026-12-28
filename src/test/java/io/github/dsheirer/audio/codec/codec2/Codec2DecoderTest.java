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

package io.github.dsheirer.audio.codec.codec2;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Codec 2 decoder properties.  Frames are packed here from the field layout, and the synthesized audio is checked for
 * the pitch, level and formants that they describe.  There's no comparison to audio from the reference decoder.
 */
public class Codec2DecoderTest
{
    private static final int SAMPLE_RATE = 8000;

    /**
     * Packs Gray coded fields, most significant bit first
     */
    private static class Packer
    {
        private final byte[] mData = new byte[8];
        private int mPointer;

        Packer add(int value, int length)
        {
            int gray = value ^ (value >> 1);

            for(int x = length - 1; x >= 0; x--, mPointer++)
            {
                mData[mPointer / 8] |= (byte)(((gray >> x) & 1) << (7 - mPointer % 8));
            }

            return this;
        }
    }

    /**
     * 3200 mode frame
     * @param lspDeltas indexes of the LSP frequency differences
     */
    private static byte[] frame3200(boolean voiced, int pitch, int energy, int[] lspDeltas)
    {
        Packer packer = new Packer().add(voiced ? 1 : 0, 1).add(voiced ? 1 : 0, 1).add(pitch, 7).add(energy, 5);

        for(int delta: lspDeltas)
        {
            packer.add(delta, 5);
        }

        assertEquals(64, packer.mPointer);
        return packer.mData;
    }

    /**
     * Decodes repeats of the frame, and drops the first 80 ms
     */
    private static float[] steadyState(Codec2Mode mode, byte[] frame, int repeats)
    {
        Codec2Decoder decoder = new Codec2Decoder(mode);
        float[] audio = new float[repeats * mode.getSamplesPerFrame()];

        for(int x = 0; x < repeats; x++)
        {
            float[] decoded = decoder.decode(frame, 0);
            System.arraycopy(decoded, 0, audio, x * decoded.length, decoded.length);
        }

        return java.util.Arrays.copyOfRange(audio, 640, audio.length);
    }

    private static double power(float[] audio)
    {
        double sum = 0;

        for(float sample: audio)
        {
            sum += sample * sample;
        }

        return sum / audio.length;
    }

    private static double power(float[] audio, double frequency)
    {
        double real = 0;
        double imaginary = 0;

        for(int x = 0; x < audio.length; x++)
        {
            double window = 0.5 - 0.5 * Math.cos(2 * Math.PI * x / audio.length);
            real += window * audio[x] * Math.cos(2 * Math.PI * frequency * x / SAMPLE_RATE);
            imaginary += window * audio[x] * Math.sin(2 * Math.PI * frequency * x / SAMPLE_RATE);
        }

        return real * real + imaginary * imaginary;
    }

    /**
     * Evenly spaced LSPs: 375 Hz apart
     */
    private static int[] flat()
    {
        return new int[]{14, 14, 14, 10, 11, 10, 14, 14, 14, 14};
    }

    @Test
    void evenlySpacedLSPsAreAFlatSpectrum()
    {
        double[] lsp = new double[10];

        for(int x = 0; x < 10; x++)
        {
            lsp[x] = (x + 1) * Math.PI / 11;
        }

        double[] expected = new double[11];
        expected[0] = 1.0;
        assertArrayEquals(expected, Codec2Decoder.toPredictor(lsp), 1E-9);
    }

    @Test
    void voicedSpeechHasThePitch()
    {
        //Pitch is 50 to 400 Hz in 128 steps
        for(int index: new int[]{40, 64, 100})
        {
            double pitch = 50.0 + index * 350.0 / 128.0;
            float[] audio = steadyState(Codec2Mode.MODE_3200, frame3200(true, index, 24, flat()), 50);
            //Second harmonic: the first is attenuated for a low pitch.  The synthesis rounds to 15.6 Hz bins.
            double best = 0;
            double peak = 0;

            for(double frequency = 1.5 * pitch; frequency < 2.5 * pitch; frequency += 1)
            {
                double power = power(audio, frequency);

                if(power > peak)
                {
                    peak = power;
                    best = frequency;
                }
            }

            assertEquals(2 * pitch, best, 9.0);
            assertTrue(power(audio, 1.5 * pitch) < peak / 30, "energy is at the harmonics");
        }
    }

    @Test
    void levelFollowsTheEnergy()
    {
        for(boolean voiced: new boolean[]{true, false})
        {
            for(int energy: new int[]{20, 26})
            {
                //The encoder's window normalization makes the energy 1/512 of the mean square of 16-bit samples
                double decibels = -10.0 + energy * 50.0 / 32.0;
                double expected = decibels + 10 * Math.log10(512) - 20 * Math.log10(32768);
                float[] audio = steadyState(Codec2Mode.MODE_3200, frame3200(voiced, 80, energy, flat()), 100);
                assertEquals(expected, 10 * Math.log10(power(audio)), 2.0, "voiced " + voiced + " energy " + energy);
            }
        }
    }

    @Test
    void closeLSPsAreFormants()
    {
        //LSPs at 475/525 and 1475/1525 Hz, and the others spread across the band
        int[] deltas = {18, 1, 18, 7, 1, 11, 15, 15, 13, 13};
        float[] audio = steadyState(Codec2Mode.MODE_3200, frame3200(true, 18, 24, deltas), 50);
        double pitch = 50.0 + 18 * 350.0 / 128.0;
        double[] harmonics = new double[34];

        for(int x = 1; x < harmonics.length; x++)
        {
            for(double offset = -9; offset <= 9; offset += 1)
            {
                harmonics[x] = Math.max(harmonics[x], power(audio, x * pitch + offset));
            }
        }

        //Harmonics near 500 Hz (5) and 1000 Hz (10)
        assertTrue(harmonics[5] > 30 * harmonics[8], "formant at 500 Hz");
    }

    @Test
    void frameLengths()
    {
        assertEquals(160, new Codec2Decoder(Codec2Mode.MODE_3200).decode(new byte[16], 8).length);
        assertEquals(320, new Codec2Decoder(Codec2Mode.MODE_1600).decode(new byte[16], 0).length);
    }

    @Test
    void randomFramesAreBounded()
    {
        Random random = new Random(1);

        for(Codec2Mode mode: Codec2Mode.values())
        {
            Codec2Decoder decoder = new Codec2Decoder(mode);

            for(int x = 0; x < 1000; x++)
            {
                byte[] frame = new byte[8];
                random.nextBytes(frame);

                for(float sample: decoder.decode(frame, 0))
                {
                    assertTrue(sample >= -1.0f && sample <= 1.0f, "sample " + sample);
                }
            }
        }
    }

    @Test
    void resetRepeatsTheVoicedAudio()
    {
        byte[] frame = frame3200(true, 64, 26, flat());
        Codec2Decoder decoder = new Codec2Decoder(Codec2Mode.MODE_3200);
        float[] first = decoder.decode(frame, 0);
        decoder.decode(frame, 0);
        decoder.reset();
        assertArrayEquals(first, decoder.decode(frame, 0), 1E-6f);
    }
}
