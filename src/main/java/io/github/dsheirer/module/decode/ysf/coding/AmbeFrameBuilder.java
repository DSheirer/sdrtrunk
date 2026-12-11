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

package io.github.dsheirer.module.decode.ysf.coding;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Builds a 72-bit AMBE+2 half-rate (3600 bps) voice frame, as transmitted by DMR, NXDN and YSF V/D mode type 1, from
 * the 49 voice parameter bits that YSF V/D mode type 2 transmits with its own (repetition) error protection.  The JMBE
 * library decodes the 72-bit frame form.
 *
 * Voice parameter bits: a (12 bits), b (12 bits) and c (25 bits).  Frame vectors:
 * <ul>
 *     <li>c0: Golay (24,12) code word of a</li>
 *     <li>c1: Golay (23,12) code word of b, XOR a pseudo-random modulation vector seeded from a</li>
 *     <li>c2: the 25 bits of c, unprotected</li>
 * </ul>
 * The vectors are interleaved across 4 bit columns: the frame bit at index p belongs to column p % 4.  Vector c0
 * occupies column 0 and the start of column 1, c1 the rest of column 1 and the start of column 2, and c2 the rest of
 * column 2 and column 3.
 */
public class AmbeFrameBuilder
{
    public static final int FRAME_LENGTH = 72;
    private static final int[] C0_POSITIONS = new int[24];
    private static final int[] C1_POSITIONS = new int[23];
    private static final int[] C2_POSITIONS = new int[25];

    static
    {
        int c0 = 0, c1 = 0, c2 = 0;

        //Column 0 (18 bits) and the first 6 bits of column 1 carry c0
        for(int p = 0; p < FRAME_LENGTH; p += 4)
        {
            C0_POSITIONS[c0++] = p;
        }

        for(int p = 1; c0 < 24; p += 4)
        {
            C0_POSITIONS[c0++] = p;
        }

        //Remaining 12 bits of column 1 and the first 11 bits of column 2 carry c1
        for(int p = 25; p < FRAME_LENGTH; p += 4)
        {
            C1_POSITIONS[c1++] = p;
        }

        for(int p = 2; c1 < 23; p += 4)
        {
            C1_POSITIONS[c1++] = p;
        }

        //Remaining 7 bits of column 2 and column 3 (18 bits) carry c2
        for(int p = 46; p < FRAME_LENGTH; p += 4)
        {
            C2_POSITIONS[c2++] = p;
        }

        for(int p = 3; p < FRAME_LENGTH; p += 4)
        {
            C2_POSITIONS[c2++] = p;
        }
    }

    private AmbeFrameBuilder()
    {
        //Static utility class
    }

    /**
     * Builds the 72-bit AMBE+2 frame.
     * @param a voice parameter bits 0 - 11
     * @param b voice parameter bits 12 - 23
     * @param c voice parameter bits 24 - 48
     * @return frame bytes (9 bytes, MSB first)
     */
    public static byte[] build(int a, int b, int c)
    {
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FRAME_LENGTH);
        write(frame, C0_POSITIONS, YSFGolay24.encode24(a), 24);
        write(frame, C1_POSITIONS, YSFGolay24.encode23(b) ^ modulationVector(a), 23);
        write(frame, C2_POSITIONS, c, 25);
        return frame.toByteArray();
    }

    /**
     * Builds the 72-bit AMBE+2 frame from a 49-bit voice parameter vector.
     * @param parameters message containing the voice parameters
     * @param offset of the 49-bit vector in the message
     * @return frame bytes (9 bytes, MSB first)
     */
    public static byte[] build(CorrectedBinaryMessage parameters, int offset)
    {
        return build(parameters.getInt(offset, offset + 11), parameters.getInt(offset + 12, offset + 23),
            parameters.getInt(offset + 24, offset + 48));
    }

    /**
     * Writes the value MSB first into the frame positions.
     */
    private static void write(CorrectedBinaryMessage frame, int[] positions, int value, int length)
    {
        for(int x = 0; x < length; x++)
        {
            if(((value >> (length - 1 - x)) & 1) == 1)
            {
                frame.set(positions[x]);
            }
        }
    }

    /**
     * Pseudo-random modulation vector (23 bits, MSB first) applied to c1, seeded from the 12 data bits of c0.
     */
    private static int modulationVector(int seed)
    {
        int vector = 0;
        int pr = 16 * seed;

        for(int x = 0; x < 23; x++)
        {
            pr = (173 * pr + 13849) % 65536;
            vector = (vector << 1) | (pr >= 32768 ? 1 : 0);
        }

        return vector;
    }
}
