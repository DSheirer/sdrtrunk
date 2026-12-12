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

/**
 * Extended Golay (24,12,8) code used by the YSF Frame Information Channel (FICH) and by the AMBE+2 half-rate voice
 * frame (c0 vector) that sdrtrunk rebuilds from V/D mode type 2 voice.
 *
 * Code word layout (MSB first): 12 data bits, 11 Golay (23,12) check bits from generator 0xC75 and an overall even
 * parity bit.  This is the systematic form of the generator matrix in Appendix A of the Yaesu Amateur Radio Digital
 * Specifications.
 *
 * Decoding uses a syndrome table of all error patterns up to weight 3 in the 23-bit word, so it corrects up to 3 bit
 * errors and detects 4 bit errors (with the overall parity bit).
 */
public class YSFGolay24
{
    private static final int GENERATOR = 0xC75;
    private static final int[] SYNDROME_ERROR_PATTERNS = new int[2048];
    private static final int UNCORRECTABLE = -1;

    static
    {
        java.util.Arrays.fill(SYNDROME_ERROR_PATTERNS, UNCORRECTABLE);
        SYNDROME_ERROR_PATTERNS[0] = 0;

        for(int a = 0; a < 23; a++)
        {
            register(1 << a);

            for(int b = a + 1; b < 23; b++)
            {
                register((1 << a) | (1 << b));

                for(int c = b + 1; c < 23; c++)
                {
                    register((1 << a) | (1 << b) | (1 << c));
                }
            }
        }
    }

    private YSFGolay24()
    {
        //Static utility class
    }

    /**
     * Registers the 23-bit error pattern under its syndrome.
     */
    private static void register(int errorPattern)
    {
        SYNDROME_ERROR_PATTERNS[syndrome(errorPattern)] = errorPattern;
    }

    /**
     * Calculates the 11-bit syndrome of a 23-bit Golay word (12 data bits followed by 11 check bits).
     */
    private static int syndrome(int word23)
    {
        int remainder = word23 & 0x7FFFFF;

        for(int bit = 22; bit >= 11; bit--)
        {
            if((remainder & (1 << bit)) != 0)
            {
                remainder ^= GENERATOR << (bit - 11);
            }
        }

        return remainder & 0x7FF;
    }

    /**
     * Encodes the 12-bit data value as a 23-bit Golay (23,12) word: 12 data bits followed by 11 check bits.
     * @param data value (12 bits)
     * @return 23-bit code word
     */
    public static int encode23(int data)
    {
        int shifted = (data & 0xFFF) << 11;
        return shifted | syndrome(shifted);
    }

    /**
     * Encodes the 12-bit data value as a 24-bit extended Golay (24,12) word: 23-bit Golay word followed by an
     * overall even parity bit.
     * @param data value (12 bits)
     * @return 24-bit code word
     */
    public static int encode24(int data)
    {
        int word23 = encode23(data);
        return (word23 << 1) | (Integer.bitCount(word23) & 1);
    }

    /**
     * Decodes a 24-bit extended Golay code word.
     * @param word24 received code word
     * @return decoded result with the 12-bit data value and the corrected bit count, or an uncorrectable result.
     */
    public static Result decode24(int word24)
    {
        int word23 = (word24 >> 1) & 0x7FFFFF;
        int errorPattern = SYNDROME_ERROR_PATTERNS[syndrome(word23)];

        if(errorPattern == UNCORRECTABLE)
        {
            return new Result(word23 >> 11, 4, false);
        }

        int corrected23 = word23 ^ errorPattern;
        int errors = Integer.bitCount(errorPattern);
        boolean parityError = ((Integer.bitCount(corrected23) & 1) != (word24 & 1));

        if(parityError)
        {
            //With 3 corrected errors in the 23-bit word, a parity mismatch indicates 4+ errors
            if(errors == 3)
            {
                return new Result(corrected23 >> 11, 4, false);
            }

            errors++;
        }

        return new Result(corrected23 >> 11, errors, true);
    }

    /**
     * Decodes a 23-bit Golay code word.
     * @param word23 received code word
     * @return decoded result with the 12-bit data value and the corrected bit count, or an uncorrectable result.
     */
    public static Result decode23(int word23)
    {
        word23 &= 0x7FFFFF;
        int errorPattern = SYNDROME_ERROR_PATTERNS[syndrome(word23)];

        if(errorPattern == UNCORRECTABLE)
        {
            return new Result(word23 >> 11, 4, false);
        }

        return new Result((word23 ^ errorPattern) >> 11, Integer.bitCount(errorPattern), true);
    }

    /**
     * Golay decode result.
     * @param data decoded 12-bit data value, or the uncorrected data bits when the word is not correctable.
     * @param errors count of corrected bit errors.
     * @param correctable true if the word was corrected (or had no errors).
     */
    public record Result(int data, int errors, boolean correctable)
    {
    }
}
