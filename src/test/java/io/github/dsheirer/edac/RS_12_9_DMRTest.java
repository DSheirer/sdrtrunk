/*
 * *****************************************************************************
 * Copyright (C) 2014-2025 Dennis Sheirer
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

package io.github.dsheirer.edac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * RS(12,9,4) has a minimum distance of 4, so it corrects any single symbol error and detects any two symbol error.
 */
public class RS_12_9_DMRTest
{
    //Hytera XPT channel grant full link control, valid with the terminator mask
    private static final String CODEWORD = "496850100034002AF91A770C";
    private static final int MASK = 0x99;
    private static final int[] ERROR_VALUES = {0x01, 0x80, 0x55, 0xFF, 0x3C};

    private static CorrectedBinaryMessage withErrors(int[] positions, int[] values)
    {
        CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(CODEWORD);

        for(int x = 0; x < positions.length; x++)
        {
            int index = positions[x] * 8;
            message.setByte(index, (byte)(message.getByte(index) ^ values[x]));
        }

        return message;
    }

    @Test
    public void validCodewordHasNoErrors()
    {
        CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(CODEWORD);
        assertEquals(0, RS_12_9_DMR.correct(message, MASK));
        assertEquals(0, message.getCorrectedBitCount());
    }

    @Test
    public void everySingleSymbolErrorIsCorrected()
    {
        CorrectedBinaryMessage original = CorrectedBinaryMessage.loadHex(CODEWORD);

        for(int position = 0; position < 12; position++)
        {
            for(int value = 1; value < 256; value++)
            {
                CorrectedBinaryMessage message = withErrors(new int[]{position}, new int[]{value});
                assertEquals(0, RS_12_9_DMR.correct(message, MASK), "position " + position + " value " + value);
                assertEquals(Integer.bitCount(value), message.getCorrectedBitCount());
                assertEquals(original, message);
            }
        }
    }

    @Test
    public void twoSymbolErrorsAreDetectedNotCorrected()
    {
        for(int a = 0; a < 12; a++)
        {
            for(int b = a + 1; b < 12; b++)
            {
                for(int valueA : ERROR_VALUES)
                {
                    for(int valueB : ERROR_VALUES)
                    {
                        CorrectedBinaryMessage message = withErrors(new int[]{a, b}, new int[]{valueA, valueB});
                        String label = "positions " + a + "," + b + " values " + valueA + "," + valueB;
                        assertNotEquals(0, RS_12_9_DMR.correct(message, MASK), label);
                        assertEquals(RS_12_9_DMR.ERRORS_CANT_BE_CORRECTED, message.getCorrectedBitCount(), label);
                    }
                }
            }
        }
    }

    /**
     * GF(256) multiply with the DMR primitive polynomial 0x11D.
     */
    private static int multiply(int a, int b)
    {
        int product = 0;

        while(b != 0)
        {
            if((b & 1) != 0)
            {
                product ^= a;
            }

            a <<= 1;

            if((a & 0x100) != 0)
            {
                a ^= 0x11D;
            }

            b >>= 1;
        }

        return product;
    }

    /**
     * Residual of the received message: the parity calculated from symbols 0-8 xor the unmasked received parity.
     */
    private static int residual(CorrectedBinaryMessage message)
    {
        int[] parity = new int[3];

        for(int x = 0; x < 9; x++)
        {
            int feedback = (0xFF & message.getByte(x * 8)) ^ parity[0];
            parity[0] = parity[1] ^ multiply(0x0E, feedback);
            parity[1] = parity[2] ^ multiply(0x38, feedback);
            parity[2] = multiply(0x40, feedback);
        }

        int value = 0;

        for(int x = 0; x < 3; x++)
        {
            value = (value << 8) | (parity[x] ^ (0xFF & message.getByte((x + 9) * 8)) ^ MASK);
        }

        return value;
    }

    @Test
    public void rejectedTrialCorrectionLeavesTheMessageAndResidualUnchanged()
    {
        //This two-symbol error has an error locator root inside the codeword, so a correction is tried and undone
        CorrectedBinaryMessage message = withErrors(new int[]{0, 1}, new int[]{0x01, 0x01});
        CorrectedBinaryMessage received = withErrors(new int[]{0, 1}, new int[]{0x01, 0x01});
        int expected = residual(received);
        assertNotEquals(0, expected);
        assertEquals(expected, RS_12_9_DMR.correct(message, MASK));
        assertEquals(received, message);
    }

    @Test
    public void rejectedCodewordReturnsTheParityResidual()
    {
        //With both errors in the parity symbols, the residual is the error pattern itself
        CorrectedBinaryMessage message = withErrors(new int[]{9, 11}, new int[]{0x12, 0x34});
        assertEquals(0x120034, RS_12_9_DMR.correct(message, MASK));
        assertEquals(RS_12_9_DMR.ERRORS_CANT_BE_CORRECTED, message.getCorrectedBitCount());
    }
}
