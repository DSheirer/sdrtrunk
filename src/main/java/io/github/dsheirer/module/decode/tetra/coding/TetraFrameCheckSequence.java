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

package io.github.dsheirer.module.decode.tetra.coding;

import io.github.dsheirer.bits.BinaryMessage;

/**
 * TETRA LLC 32-bit frame check sequence (EN 300 392-2 annex C): the first 32 bits of the frame (all of them when the
 * frame is shorter) are complemented, the result is multiplied by x^32 and divided by the generator polynomial
 * 0x04C11DB7, and the remainder is complemented.  For frames of 32 bits or more this is CRC-32/BZIP2.
 */
public class TetraFrameCheckSequence
{
    private static final int POLYNOMIAL = 0x04C11DB7;
    public static final int LENGTH = 32;

    private TetraFrameCheckSequence()
    {
    }

    /**
     * Calculates the frame check sequence
     * @param message containing the frame
     * @param start of the frame (inclusive)
     * @param end of the frame (exclusive)
     * @return frame check sequence, transmitted most significant bit first
     */
    public static int calculate(BinaryMessage message, int start, int end)
    {
        int remainder = 0;

        for(int x = start; x < end; x++)
        {
            boolean bit = message.get(x) ^ (x - start < LENGTH);
            boolean feedback = (remainder < 0) ^ bit;
            remainder <<= 1;

            if(feedback)
            {
                remainder ^= POLYNOMIAL;
            }
        }

        return ~remainder;
    }

    /**
     * Checks the frame check sequence that follows the frame
     * @param message containing the frame followed by the 32-bit frame check sequence
     * @param start of the frame (inclusive)
     * @param end of the frame (exclusive) and start of the frame check sequence
     * @return true if the frame check sequence is present and correct
     */
    public static boolean check(BinaryMessage message, int start, int end)
    {
        if(start < 0 || end < start || end + LENGTH > message.size())
        {
            return false;
        }

        int received = 0;

        for(int x = end; x < end + LENGTH; x++)
        {
            received = (received << 1) | (message.get(x) ? 1 : 0);
        }

        return received == calculate(message, start, end);
    }
}
