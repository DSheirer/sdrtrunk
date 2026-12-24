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

import jmbe.edac.Golay23;
import jmbe.edac.Golay24;

/**
 * Converts OpenSky's AMBE+2 voice frame to the 72-bit AMBE 3600 x 2450 frame of DMR and P25 phase 2, for the JMBE library.
 *
 * OpenSky sends 48 bits without error correction, since the packet code protects them.  They are the 49 bits of the
 * 2450 bps frame, in the same order, without the final bit.  The first six bits on the air are the end of the frame.
 */
final class OpenSkyAmbeFrame
{
    private static final int BYTES = 9;
    //Pitch values from here are not voice
    private static final int FIRST_NON_VOICE_PITCH = 120;
    //Position in the 72-bit frame of the bits of each vector
    private static final int[] C0 = {0, 4, 8, 12, 16, 20, 24, 28, 32, 36, 40, 44, 48, 52, 56, 60, 64, 68, 1, 5, 9, 13, 17, 21};
    private static final int[] C1 = {25, 29, 33, 37, 41, 45, 49, 53, 57, 61, 65, 69, 2, 6, 10, 14, 18, 22, 26, 30, 34, 38, 42};
    private static final int[] C2 = {46, 50, 54, 58, 62, 66, 70, 3, 7, 11, 15};
    private static final int[] C3 = {19, 23, 27, 31, 35, 39, 43, 47, 51, 55, 59, 63, 67, 71};

    private OpenSkyAmbeFrame()
    {
    }

    /** The 49 bits of the 2450 bps frame, with zero for the bit that OpenSky doesn't send. */
    private static long unpack(long frame)
    {
        return ((frame << 6 | frame >>> 42) & 0xFFFFFFFFFFFFL) << 1;
    }

    /**
     * Indicates that the frame isn't speech: all zeros, or the fill that follows the end of the speech.
     * @param frame of 48 bits, as transmitted
     */
    static boolean isSilence(long frame)
    {
        long bits = unpack(frame);
        int pitch = (int)(bits >>> 45) << 3 | (int)(bits >>> 9) & 7;
        return frame == 0 || pitch >= FIRST_NON_VOICE_PITCH;
    }

    /**
     * Converts a voice frame.
     * @param frame of 48 bits, as transmitted
     * @return 9 octets, with error correction and interleaving
     */
    static byte[] convert(long frame)
    {
        long bits = unpack(frame);
        int u0 = (int)(bits >>> 37) & 0xFFF;
        int u1 = (int)(bits >>> 25) & 0xFFF;
        int c0 = u0 << 11 | checksum(u0, Golay24.CHECKSUMS);
        c0 = c0 << 1 | Integer.bitCount(c0) & 1;
        int c1 = (u1 << 11 | checksum(u1, Golay23.CHECKSUMS)) ^ scrambler(u0);
        byte[] converted = new byte[BYTES];
        place(converted, C0, c0);
        place(converted, C1, c1);
        place(converted, C2, (int)(bits >>> 14) & 0x7FF);
        place(converted, C3, (int)bits & 0x3FFF);
        return converted;
    }

    private static int checksum(int data, int[] checksums)
    {
        int checksum = 0;

        for(int x = 0; x < 12; x++)
        {
            if((data >>> (11 - x) & 1) == 1)
            {
                checksum ^= checksums[x];
            }
        }

        return checksum;
    }

    /** Pseudo random sequence for the second vector, seeded by the first (TIA-102.BABA). */
    private static int scrambler(int seed)
    {
        int value = 16 * seed;
        int sequence = 0;

        for(int x = 0; x < C1.length; x++)
        {
            value = (173 * value + 13849) & 0xFFFF;
            sequence = sequence << 1 | value >>> 15;
        }

        return sequence;
    }

    private static void place(byte[] frame, int[] positions, int value)
    {
        for(int x = 0; x < positions.length; x++)
        {
            if((value >>> (positions.length - 1 - x) & 1) == 1)
            {
                frame[positions[x] / 8] |= (byte)(0x80 >>> (positions[x] % 8));
            }
        }
    }
}
