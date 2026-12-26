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

/**
 * TETRA (K1 + 16, K1) block code (EN 300 392-2 clause 8.2.3.3): an ITU-T X.25 CRC-16 with initial fill of ones and
 * inverted remainder, appended to the K1 information bits.
 */
public class TetraBlockCode
{
    private static final int POLYNOMIAL = 0x1021;

    private TetraBlockCode()
    {
    }

    /**
     * Calculates the 16 parity bits
     * @param bits containing the information bits at the start
     * @param length of the information bits (K1)
     * @return parity value, transmitted most significant bit first
     */
    public static int parity(boolean[] bits, int length)
    {
        int crc = 0xFFFF;

        for(int x = 0; x < length; x++)
        {
            boolean feedback = (((crc >> 15) & 1) == 1) ^ bits[x];
            crc = (crc << 1) & 0xFFFF;

            if(feedback)
            {
                crc ^= POLYNOMIAL;
            }
        }

        return crc ^ 0xFFFF;
    }

    /**
     * Checks the block code
     * @param bits containing K1 information bits followed by the 16 parity bits
     * @param length of the information bits (K1)
     * @return true if the parity is correct
     */
    public static boolean check(boolean[] bits, int length)
    {
        int received = 0;

        for(int x = 0; x < 16; x++)
        {
            received = (received << 1) | (bits[length + x] ? 1 : 0);
        }

        return received == parity(bits, length);
    }
}
