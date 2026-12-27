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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Random;

/** Synthetic OpenSky signals */
public class OpenSkyTestSignal
{
    /** Deviation of the inner levels, in Hertz */
    public static final double DEVIATION = 800;

    private OpenSkyTestSignal()
    {
    }

    /**
     * Creates slots with the fixed sync symbols, alternating slot types, and random content.
     * @param slots to create
     * @param seed for the content
     * @return levels, 0 to 3, of all of the slots' symbols
     */
    public static int[] slots(int slots, long seed)
    {
        Random random = new Random(seed);
        int[] levels = new int[slots * OpenSkySlot.LENGTH];

        for(int slot = 0; slot < slots; slot++)
        {
            int start = slot * OpenSkySlot.LENGTH;

            for(int x = 0; x < OpenSkySlot.LENGTH; x++)
            {
                levels[start + x] = random.nextInt(4);
            }

            for(int x = 0; x < OpenSkySlot.SYNC_POSITIONS.length; x++)
            {
                levels[start + OpenSkySlot.SYNC_POSITIONS[x]] = OpenSkySlot.SYNC_LEVELS[x];
            }

            levels[start + OpenSkySlot.TYPE] = slot % 2 == 0 ? 0 : 3;
        }

        return levels;
    }

    /**
     * Creates random symbols
     * @param count of symbols
     * @param seed for the symbols
     * @return levels 0 to 3
     */
    public static int[] random(int count, long seed)
    {
        Random random = new Random(seed);
        int[] levels = new int[count];

        for(int x = 0; x < count; x++)
        {
            levels[x] = random.nextInt(4);
        }

        return levels;
    }

    /**
     * Joins symbol sequences
     */
    public static int[] join(int[]... sequences)
    {
        int length = 0;

        for(int[] sequence : sequences)
        {
            length += sequence.length;
        }

        int[] joined = new int[length];
        int offset = 0;

        for(int[] sequence : sequences)
        {
            System.arraycopy(sequence, 0, joined, offset, sequence.length);
            offset += sequence.length;
        }

        return joined;
    }

    /**
     * Frequency modulates the symbols, with filtered transitions, a carrier offset and noise.
     * @param levels 0 to 3
     * @param sampleRate of the samples
     * @param offset carrier offset in Hertz
     * @param noise standard deviation of the noise added to each of I and Q, relative to an amplitude of 1
     * @return samples
     */
    public static ComplexSamples modulate(int[] levels, double sampleRate, double offset, double noise)
    {
        Random random = new Random(77);
        int length = (int)((levels.length + 1) * sampleRate / OpenSkyDemodulator.BAUD);
        float[] i = new float[length];
        float[] q = new float[length];
        int smoothing = Math.max(1, (int)Math.round(0.25 * sampleRate / OpenSkyDemodulator.BAUD));
        double[] history = new double[smoothing];
        double sum = 0;
        double phase = 0.72;

        for(int x = 0; x < length; x++)
        {
            int symbol = Math.min(levels.length - 1, (int)((double)OpenSkyDemodulator.BAUD * x / sampleRate));
            double frequency = (2 * levels[symbol] - 3) * DEVIATION;
            sum += frequency - history[x % smoothing];
            history[x % smoothing] = frequency;
            phase += 2 * Math.PI * (sum / smoothing + offset) / sampleRate;
            i[x] = (float)(Math.cos(phase) + noise * random.nextGaussian());
            q[x] = (float)(Math.sin(phase) + noise * random.nextGaussian());
        }

        return new ComplexSamples(i, q, 0);
    }

    /**
     * Packs the symbols as a bitstream recording, four dibits per byte.
     * @param levels 0 to 3, a multiple of four
     * @return bytes
     */
    public static byte[] bits(int[] levels)
    {
        byte[] bytes = new byte[levels.length / 4];

        for(int x = 0; x < bytes.length * 4; x++)
        {
            bytes[x / 4] |= (byte)(OpenSkySlot.toDibit(levels[x]).getValue() << (6 - 2 * (x % 4)));
        }

        return bytes;
    }

    /**
     * Expected hexadecimal content of a slot
     * @param levels of the signal
     * @param start of the slot in the levels
     * @return hex
     */
    public static String hex(int[] levels, int start)
    {
        int[] slot = new int[OpenSkySlot.LENGTH];
        System.arraycopy(levels, start, slot, 0, slot.length);
        return new OpenSkyMessage(0, slot, 0, false).getHex();
    }
}
