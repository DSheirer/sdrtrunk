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
 * YSF whitening sequence.  PN (9,5) generator with the shift register (S08 - S00) initialized to 1 1 1 0 0 1 0 0 1
 * at the start of each unit.  The output is S00 and the feedback S00 XOR S04 shifts into S08.
 *
 * The whitening applies to each Data Channel (DCH) unit before the CRC is added, and to each V/D mode type 2 voice
 * channel (VCH + VeCH) block.
 */
public class YSFWhitening
{
    private static final int INITIAL_VALUE = 0x1C9;
    /**
     * Longest whitened unit: 160 bits (DCH unit for HC, TC, V/D mode type 1 and data full rate).
     */
    public static final int MAX_LENGTH = 160;
    private static final boolean[] SEQUENCE = new boolean[MAX_LENGTH];

    static
    {
        int register = INITIAL_VALUE;

        for(int x = 0; x < MAX_LENGTH; x++)
        {
            SEQUENCE[x] = (register & 1) == 1;
            int feedback = (register ^ (register >> 4)) & 1;
            register = (register >> 1) | (feedback << 8);
        }
    }

    private YSFWhitening()
    {
        //Static utility class
    }

    /**
     * Whitening sequence bit at the index.
     * @param index 0 - 159
     * @return true for a 1 bit.
     */
    public static boolean get(int index)
    {
        return SEQUENCE[index];
    }

    /**
     * Applies (XOR) the whitening sequence to the message in place, starting at the offset.  Applying the sequence
     * twice restores the original message.
     * @param message to (de)whiten
     * @param offset of the first bit of the whitened unit
     * @param length in bits, up to 160
     */
    public static void apply(BinaryMessage message, int offset, int length)
    {
        for(int x = 0; x < length; x++)
        {
            if(SEQUENCE[x])
            {
                message.flip(offset + x);
            }
        }
    }
}
