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
 * TETRAPOL frame scrambling sequence (PAS 0001-2 6.1.5.1).
 *
 * The s(k) sequence has a period of 127: s(k) = 1 for k = 0 to 6 and s(k) = s(k-1) XOR s(k-7) for k > 6.  The
 * scrambling sequence for scrambling parameter SCR (0 - 127) is S(SCR,k) = s(k + SCR), except that SCR 0 disables
 * scrambling: S(0,k) = 0.  The scrambling sequence is applied to the 152 bits that follow the frame synchronization.
 */
public class Scrambler
{
    /**
     * Number of scrambling parameter values
     */
    public static final int SCRAMBLING_PARAMETER_COUNT = 128;
    /**
     * Number of scrambled bits in a frame
     */
    public static final int FRAME_DATA_LENGTH = 152;
    private static final int PERIOD = 127;
    private static final boolean[] SEQUENCE = new boolean[PERIOD];
    private static final boolean[][] SCRAMBLING = new boolean[SCRAMBLING_PARAMETER_COUNT][FRAME_DATA_LENGTH];

    static
    {
        for(int k = 0; k < PERIOD; k++)
        {
            SEQUENCE[k] = k < 7 || (SEQUENCE[k - 1] ^ SEQUENCE[k - 7]);
        }

        for(int scr = 1; scr < SCRAMBLING_PARAMETER_COUNT; scr++)
        {
            for(int k = 0; k < FRAME_DATA_LENGTH; k++)
            {
                SCRAMBLING[scr][k] = SEQUENCE[(k + scr) % PERIOD];
            }
        }
    }

    private Scrambler()
    {
    }

    /**
     * Scrambling bit S(SCR,k)
     * @param scr scrambling parameter 0 - 127
     * @param k index of the bit following the frame synchronization, 0 - 151
     * @return scrambling bit
     */
    public static boolean get(int scr, int k)
    {
        return SCRAMBLING[scr][k];
    }

    /**
     * Scrambling sequence for the scrambling parameter.
     * @param scr scrambling parameter 0 - 127
     * @return 152-bit sequence (do not modify)
     */
    public static boolean[] getSequence(int scr)
    {
        return SCRAMBLING[scr];
    }

    /**
     * Base s(k) sequence value
     * @param k index (any non-negative value)
     * @return sequence bit
     */
    public static boolean getBaseSequence(int k)
    {
        return SEQUENCE[k % PERIOD];
    }
}
