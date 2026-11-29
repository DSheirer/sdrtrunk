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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.BinaryMessage;

/**
 * EDACS control channel BCH(40,28) error detection.  The code is BCH(63,51,5) shortened by 23 bits: 28 message bits
 * followed by 12 parity bits.
 *
 * This class detects errors and does not correct them.  The control channel sends each word three times and the
 * copies are majority voted before this check.
 */
public class BCH_40_28_EDACS
{
    public static final int CODEWORD_LENGTH = 40;
    private static final int MESSAGE_LENGTH = 28;
    private static final int PARITY_LENGTH = 12;

    /**
     * Generator polynomial x12 + x10 + x8 + x5 + x4 + x3 + 1, which is the product of the minimal polynomials of
     * alpha (x6 + x + 1) and alpha cubed (x6 + x4 + x2 + x + 1) in GF(64).
     */
    private static final long GENERATOR = 0x1539;

    /**
     * Calculates the parity bits for a message.
     * @param message with 28 bits
     * @return 12 parity bits
     */
    public static int getParity(int message)
    {
        long remainder = (long)message << PARITY_LENGTH;

        for(int bit = CODEWORD_LENGTH - 1; bit >= PARITY_LENGTH; bit--)
        {
            if((remainder & (1L << bit)) != 0)
            {
                remainder ^= (GENERATOR << (bit - PARITY_LENGTH));
            }
        }

        return (int)remainder;
    }

    /**
     * Indicates if the 40-bit codeword that starts at the offset is a valid codeword.
     * @param message containing the codeword
     * @param offset to the first bit of the codeword
     * @return true if the parity bits match the message bits
     */
    public static boolean passes(BinaryMessage message, int offset)
    {
        int parity = message.getInt(offset + MESSAGE_LENGTH, offset + CODEWORD_LENGTH - 1);
        return getParity(message.getInt(offset, offset + MESSAGE_LENGTH - 1)) == parity;
    }
}
