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

package io.github.dsheirer.module.decode.p25.hvd;

import io.github.dsheirer.edac.ReedSolomonTestEncoder;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.math.BigInteger;
import java.util.Random;

/** Synthetic P25 HVD signals */
public class HvdTestSignal
{
    public static final String SYNC = "5575F5FF77FF";

    private HvdTestSignal()
    {
    }

    /** Frames whose slots all have different random payloads */
    public static String randomFrames(int frames, long seed)
    {
        Random random = new Random(seed);
        StringBuilder sb = new StringBuilder();
        for(int x = 0; x < frames; x++)
        {
            sb.append(SYNC).append(randomHex(276, random));
        }
        return sb.toString();
    }

    public static String randomHex(int length, Random random)
    {
        StringBuilder sb = new StringBuilder();
        for(int x = 0; x < length; x++)
        {
            sb.append(Integer.toHexString(random.nextInt(16)).toUpperCase());
        }
        return sb.toString();
    }

    /**
     * Encodes a slot
     * @param payload 44 hex digits
     * @param nac 3 hex digits
     * @param format 0 for control or 2 for user data
     * @param number the 8-bit field after the format
     * @return 69 hex digits
     */
    public static String slot(String payload, String nac, int format, int number)
    {
        BigInteger bits = new BigInteger(payload + nac, 16).shiftLeft(10).or(BigInteger.valueOf(format << 8 | number));
        int[] message = new int[35];

        for(int x = 0; x < 33; x++)
        {
            message[x] = bits.shiftRight(6 * x).intValue() & 0x3F;
        }

        int[] codeword = ReedSolomonTestEncoder.encode(message);
        BigInteger slot = BigInteger.ZERO;

        //Three groups of a 2-bit field and 15 symbols. The first 12 of the 28 parity symbols are sent.
        for(int x = 0; x < 45; x++)
        {
            slot = slot.shiftLeft(x % 15 == 0 ? 8 : 6).or(BigInteger.valueOf(codeword[60 - x]));
        }

        return String.format("%069X", slot);
    }

    /** Modulates the symbols, with a carrier offset, a symbol clock in the envelope, and noise. */
    public static ComplexSamples modulate(String hex, double sampleRate, int baud, double offset, double noise)
    {
        Random random = new Random(123);
        int length = (int)((2 * hex.length() + 1) * sampleRate / baud);
        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0.72;
        int previous = 0;
        for(int x = 0; x < length; x++)
        {
            double position = (double)baud * x / sampleRate;
            int symbol = (int)position;
            if(symbol != previous)
            {
                int dibit = Character.digit(hex.charAt((symbol - 1) / 2), 16) >> (symbol % 2 == 1 ? 2 : 0) & 3;
                phase += Math.PI / 4 * new int[]{1, 3, -1, -3}[dibit];
                previous = symbol;
            }
            double amplitude = 0.7 - 0.3 * Math.cos(2 * Math.PI * position);
            double angle = phase + 2 * Math.PI * offset * x / sampleRate;
            i[x] = (float)(amplitude * Math.cos(angle) + noise * random.nextGaussian());
            q[x] = (float)(amplitude * Math.sin(angle) + noise * random.nextGaussian());
        }
        return new ComplexSamples(i, q, 0);
    }
}
