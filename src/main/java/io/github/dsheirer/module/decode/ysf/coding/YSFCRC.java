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

import io.github.dsheirer.bits.BinaryMessage;

/**
 * YSF 16-bit CRC for the Frame Information Channel (FICH) and the Data Channel (DCH) units.
 *
 * Generator polynomial x^16 + x^12 + x^5 + 1 (CCITT), registers initialized to zero, MSB first, and all bits
 * inverted at the end.  The CRC follows the protected bits.
 */
public class YSFCRC
{
    private static final int POLYNOMIAL = 0x1021;

    private YSFCRC()
    {
        //Static utility class
    }

    /**
     * Calculates the CRC over the message bits.
     * @param message containing the bits
     * @param offset of the first protected bit
     * @param length count of protected bits
     * @return calculated CRC value (16 bits)
     */
    public static int calculate(BinaryMessage message, int offset, int length)
    {
        int crc = 0;

        for(int x = offset; x < offset + length; x++)
        {
            boolean feedback = ((crc & 0x8000) != 0) ^ message.get(x);
            crc = (crc << 1) & 0xFFFF;

            if(feedback)
            {
                crc ^= POLYNOMIAL;
            }
        }

        return crc ^ 0xFFFF;
    }

    /**
     * Indicates if the CRC that follows the protected bits matches the calculated CRC.
     * @param message containing protected bits followed by the 16-bit CRC
     * @param offset of the first protected bit
     * @param length count of protected bits
     * @return true if the CRC is correct
     */
    public static boolean check(BinaryMessage message, int offset, int length)
    {
        int transmitted = message.getInt(offset + length, offset + length + 15);
        return calculate(message, offset, length) == transmitted;
    }
}
