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

package io.github.dsheirer.module.decode.m17.coding;

/**
 * M17 16-bit CRC: polynomial 0x5935, initial value 0xFFFF, most significant bit first, without a final XOR.
 */
public class M17CRC
{
    private static final int POLYNOMIAL = 0x5935;
    private static final int INITIAL_VALUE = 0xFFFF;

    private M17CRC()
    {
        //Static utility class
    }

    /**
     * Calculates the CRC
     * @param data to calculate over
     * @param length count of bytes, from the start of the data
     * @return CRC value.  The CRC of data that is followed by its own CRC is zero.
     */
    public static int calculate(byte[] data, int length)
    {
        int crc = INITIAL_VALUE;

        for(int x = 0; x < length; x++)
        {
            crc ^= (data[x] & 0xFF) << 8;

            for(int bit = 0; bit < 8; bit++)
            {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ POLYNOMIAL : crc << 1;
            }

            crc &= 0xFFFF;
        }

        return crc;
    }

    /**
     * Checks data where the final two bytes are the CRC
     * @param data with CRC
     * @param length count of bytes, including the CRC
     * @return true if the CRC is correct
     */
    public static boolean check(byte[] data, int length)
    {
        return length > 2 && calculate(data, length) == 0;
    }
}
