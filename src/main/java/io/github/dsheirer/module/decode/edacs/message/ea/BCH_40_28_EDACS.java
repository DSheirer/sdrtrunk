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
 * The minimum distance of 5 corrects up to 2 bit errors.  Correcting uses most of the code's ability to detect
 * errors: a word with 3 or more errors is often within 2 bits of another codeword.  The control channel framer only
 * accepts a correction when the corrected bits are among the least reliable bits of the word.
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
     * Error pattern for each syndrome of a 1 or 2 bit error, or 0 when the syndrome is not one of those.
     */
    private static final long[] ERROR_PATTERNS = new long[1 << PARITY_LENGTH];

    static
    {
        for(int a = 0; a < CODEWORD_LENGTH; a++)
        {
            ERROR_PATTERNS[getSyndrome(1L << a)] = 1L << a;

            for(int b = a + 1; b < CODEWORD_LENGTH; b++)
            {
                long pattern = (1L << a) | (1L << b);
                ERROR_PATTERNS[getSyndrome(pattern)] = pattern;
            }
        }
    }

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

    /**
     * Calculates the syndrome of a codeword.
     * @param codeword of 40 bits, the first bit (most significant message bit) in bit 39
     * @return syndrome, 0 for a valid codeword
     */
    private static int getSyndrome(long codeword)
    {
        int message = (int)(codeword >>> PARITY_LENGTH) & ((1 << MESSAGE_LENGTH) - 1);
        return getParity(message) ^ (int)(codeword & ((1 << PARITY_LENGTH) - 1));
    }

    /**
     * Finds the bit errors in a codeword, up to 2.
     * @param codeword of 40 bits, the first bit (most significant message bit) in bit 39
     * @return 0 for a valid codeword, the error pattern to XOR with the codeword to correct 1 or 2 bit errors, or -1
     * when the codeword has more errors than can be corrected.
     */
    public static long getErrorPattern(long codeword)
    {
        int syndrome = getSyndrome(codeword);

        if(syndrome == 0)
        {
            return 0;
        }

        long pattern = ERROR_PATTERNS[syndrome];
        return pattern == 0 ? -1 : pattern;
    }
}
