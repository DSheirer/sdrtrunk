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

/**
 * Removes the fixed mask from a packet's information field and converts it to octets, least significant bit first.
 *
 * The field starts after the packet's first two levels (the four-bit prefix).  Each octet is four levels, Gray mapped,
 * low bit pair first.  Control, call header and voice packets all use the same mask, with no variation by slot, channel
 * or site observed.
 */
final class OpenSkyScrambler
{
    /** Octets in the information field of a main packet */
    static final int MAIN_OCTETS = 33;
    /** Octets in the information field of an alternate packet */
    static final int ALTERNATE_OCTETS = 36;
    private static final int PREFIX_LEVELS = 2;
    //Octets 0-32 were found from repeated HDLC flags, and octets 33-35 from voice silence, which is all zeros.
    private static final int[] MASK = {
        0x3D, 0x86, 0xC0, 0x4F, 0x6D, 0xBC, 0x10, 0xFD, 0xCA, 0x8C, 0x0C, 0x8B,
        0x59, 0xD8, 0x4E, 0x73, 0xF6, 0x17, 0xA7, 0x3C, 0x98, 0x8A, 0x48, 0x37,
        0x4A, 0x04, 0x7B, 0x09, 0xE2, 0x9E, 0xC1, 0x51, 0x27, 0xBB, 0x4A, 0x0B};

    private OpenSkyScrambler()
    {
    }

    /**
     * Indicates that octets were sent without the mask, as the same value.
     * @param data from unmask()
     * @param first octet
     * @param end octet, exclusive
     * @param value of each octet as sent
     */
    static boolean isUnmasked(byte[] data, int first, int end, int value)
    {
        for(int x = first; x < end; x++)
        {
            if(((data[x] ^ MASK[x]) & 0xFF) != value)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Unmasked information field of a packet
     * @param packed levels of the packet, two bits each, most significant first
     * @param octets to convert, up to 36
     * @return octets, each with the first transmitted bit as the least significant bit
     */
    static byte[] unmask(byte[] packed, int octets)
    {
        byte[] data = new byte[octets];

        for(int x = 0; x < octets; x++)
        {
            int octet = MASK[x];

            for(int y = 0; y < 4; y++)
            {
                int position = PREFIX_LEVELS + 4 * x + y;
                int level = (packed[position / 4] >>> (6 - 2 * (position % 4))) & 3;
                octet ^= (level ^ (level >>> 1)) << (2 * y);
            }

            data[x] = (byte)octet;
        }

        return data;
    }
}
