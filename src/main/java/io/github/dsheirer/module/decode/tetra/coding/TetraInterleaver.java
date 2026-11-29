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
 * TETRA (K,a) block interleaver (EN 300 392-2 clause 8.2.4.1): b4(1 + (a * i) mod K) = b3(i), i = 1..K
 */
public class TetraInterleaver
{
    private TetraInterleaver()
    {
    }

    /**
     * Reverses the block interleaving
     * @param interleaved type-4 soft bits
     * @param a interleaver parameter
     * @return type-3 soft bits
     */
    public static float[] deinterleave(float[] interleaved, int a)
    {
        int length = interleaved.length;
        float[] output = new float[length];

        for(int i = 1; i <= length; i++)
        {
            output[i - 1] = interleaved[(a * i) % length];
        }

        return output;
    }

    /**
     * Applies the block interleaving
     * @param bits type-3 bits
     * @param a interleaver parameter
     * @return type-4 bits
     */
    public static boolean[] interleave(boolean[] bits, int a)
    {
        int length = bits.length;
        boolean[] output = new boolean[length];

        for(int i = 1; i <= length; i++)
        {
            output[(a * i) % length] = bits[i - 1];
        }

        return output;
    }
}
