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

package io.github.dsheirer.module.decode.tetra.coding;

/**
 * TETRA shortened (30,14) Reed-Muller code used by the Access Assignment Channel (EN 300 392-2 clause 8.2.3.2), with
 * maximum likelihood soft decision decoding.
 */
public class TetraReedMuller
{
    //Parity portion of the generator matrix: one row (16 bits) for each of the 14 information bits
    private static final String[] PARITY_ROWS =
    {
        "1001101101100000",
        "0010110111100000",
        "1111110000100000",
        "1110000000111100",
        "1001100000111010",
        "0101010000110110",
        "0010110000101110",
        "1111111111011111",
        "1000001100111001",
        "0100001010110101",
        "0010000110101101",
        "0001001001110011",
        "0000100101101011",
        "0000010011100111"
    };

    private static final int[] CODEWORDS = new int[1 << 14];

    static
    {
        int[] rows = new int[14];

        for(int row = 0; row < 14; row++)
        {
            rows[row] = (1 << (29 - row)) | Integer.parseInt(PARITY_ROWS[row], 2);
        }

        for(int message = 0; message < CODEWORDS.length; message++)
        {
            int codeword = 0;

            for(int row = 0; row < 14; row++)
            {
                if(((message >> (13 - row)) & 1) == 1)
                {
                    codeword ^= rows[row];
                }
            }

            CODEWORDS[message] = codeword;
        }
    }

    private TetraReedMuller()
    {
    }

    /**
     * Encodes the 14-bit message
     * @return 30-bit codeword with the first transmitted bit as the most significant
     */
    public static int encode(int message)
    {
        return CODEWORDS[message & 0x3FFF];
    }

    /**
     * Decode result
     * @param message 14-bit decoded value
     * @param bitErrors count of the received hard decisions that differ from the decoded codeword
     */
    public record Result(int message, int bitErrors)
    {
    }

    /**
     * Maximum likelihood decode
     * @param softBits 30 values, where positive represents a one
     * @return decoded message
     */
    public static Result decode(float[] softBits)
    {
        int hard = 0;
        float[] magnitudes = new float[30];

        for(int x = 0; x < 30; x++)
        {
            hard = (hard << 1) | (softBits[x] > 0 ? 1 : 0);
            magnitudes[29 - x] = Math.abs(softBits[x]);
        }

        int best = 0;
        float bestPenalty = Float.MAX_VALUE;

        for(int message = 0; message < CODEWORDS.length; message++)
        {
            //Penalty is the reliability sum of the positions where the codeword differs from the hard decisions
            int difference = CODEWORDS[message] ^ hard;
            float penalty = 0;

            while(difference != 0 && penalty < bestPenalty)
            {
                penalty += magnitudes[Integer.numberOfTrailingZeros(difference)];
                difference &= difference - 1;
            }

            if(penalty < bestPenalty)
            {
                bestPenalty = penalty;
                best = message;
            }
        }

        return new Result(best, Integer.bitCount(CODEWORDS[best] ^ hard));
    }
}
