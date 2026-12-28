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

package io.github.dsheirer.module.decode.hdlc;

/**
 * HDLC 16-bit frame check sequence (FCS): the reflected CCITT polynomial over octets that are transmitted least
 * significant bit first.  The FCS is transmitted inverted, least significant octet first.
 */
public class HdlcFCS
{
    public static final int INITIAL = 0xFFFF;
    /**
     * Remainder of an error free frame, including its FCS
     */
    public static final int RESIDUAL = 0xF0B8;
    private static final int POLYNOMIAL = 0x8408;

    private HdlcFCS()
    {
    }

    /**
     * Updates the remainder with an octet
     * @param crc remainder, starting from INITIAL
     * @param octet value 0 - 255
     * @return updated remainder
     */
    public static int update(int crc, int octet)
    {
        crc ^= octet;

        for(int bit = 0; bit < 8; bit++)
        {
            crc = (crc & 1) != 0 ? (crc >>> 1) ^ POLYNOMIAL : crc >>> 1;
        }

        return crc;
    }

    /**
     * Calculates the FCS
     * @param octets of the frame, without the FCS
     * @return FCS, transmitted least significant octet first
     */
    public static int calculate(byte[] octets)
    {
        int crc = INITIAL;

        for(byte octet : octets)
        {
            crc = update(crc, octet & 0xFF);
        }

        return ~crc & 0xFFFF;
    }
}
