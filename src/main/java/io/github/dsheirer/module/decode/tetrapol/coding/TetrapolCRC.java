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

package io.github.dsheirer.module.decode.tetrapol.coding;

/**
 * TETRAPOL cyclic redundancy checks:
 *
 * - Data frame 5-bit CRC with generator 1 + D^2 + D^5 over the discriminator, flag number, data and associated signalling
 *   bits (PAS 0001-2 6.2.1).
 * - Voice frame 3-bit CRC with generator 1 + D + D^3 over the discriminator, the protected voice bits and the associated
 *   signalling bits, transmitted inverted (PAS 0001-2 6.1.1).
 * - HDLC frame check sequence: the one's complement of a CRC-16 with generator x^16 + x^12 + x^5 + 1 and the first 16
 *   bits inverted (PAS 0001-3-3 7.4.1.1).
 *
 * All bit arrays are in transmission order.
 */
public class TetrapolCRC
{
    private TetrapolCRC()
    {
    }

    /**
     * Checks the data frame CRC: bits 0 - 68 are protected and bits 69 - 73 contain the CRC.
     * @param bits of the data frame (discriminator first)
     * @return true if the CRC is correct
     */
    public static boolean checkData(boolean[] bits)
    {
        boolean[] crc = new boolean[5];

        for(int x = 0; x < 69; x++)
        {
            boolean feedback = bits[x] ^ crc[0];
            crc[0] = crc[1];
            crc[1] = crc[2];
            crc[2] = crc[3] ^ feedback;
            crc[3] = crc[4];
            crc[4] = feedback;
        }

        for(int x = 0; x < 5; x++)
        {
            if(crc[x] != bits[69 + x])
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks the voice frame CRC: bits 0 - 22 are protected and bits 23 - 25 contain the inverted CRC.
     * @param bits of the voice frame protected block (discriminator first)
     * @return true if the CRC is correct
     */
    public static boolean checkVoice(boolean[] bits)
    {
        boolean[] crc = new boolean[3];

        for(int x = 0; x < 23; x++)
        {
            boolean feedback = bits[x] ^ crc[0];
            crc[0] = crc[1];
            crc[1] = crc[2] ^ feedback;
            crc[2] = feedback;
        }

        for(int x = 0; x < 3; x++)
        {
            if(crc[x] == bits[23 + x])
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks the HDLC frame check sequence.
     * @param bits of the HDLC frame including the trailing 16-bit FCS, in transmission order.
     * @param length of the frame in bits, including the FCS
     * @return true if the FCS is correct
     */
    public static boolean checkFCS(boolean[] bits, int length)
    {
        if(length < 32)
        {
            return false;
        }

        int crc = 0;

        for(int x = 0; x < 16; x++)
        {
            crc = (crc << 1) | (bits[x] ? 1 : 0);
        }

        crc ^= 0xFFFF;

        for(int x = 16; x < length; x++)
        {
            crc = (crc << 1) | (bits[x] ? 1 : 0);

            if((crc & 0x10000) != 0)
            {
                crc ^= 0x11021;
            }
        }

        return crc == 0xFFFF;
    }
}
