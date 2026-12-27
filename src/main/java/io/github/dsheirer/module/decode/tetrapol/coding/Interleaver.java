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

import io.github.dsheirer.module.decode.tetrapol.Band;

/**
 * TETRAPOL voice and data frame interleaving and UHF differential precoding (PAS 0001-2 6.1.3, 6.1.4, 6.2.3, 6.2.4).
 *
 * The interleaver maps coded bit c(j) to interleaved bit e(K(j)).  The VHF version uses the same interleaving for voice
 * and data frames: K(j) = 19 * p(j mod 8) + (3 * floor(j / 8)) mod 19 where p is the 3-bit bit reversal function.  The
 * UHF version uses a table for each of the voice and data frames.
 */
public class Interleaver
{
    public static final int LENGTH = 152;
    private static final int[] BIT_REVERSE = {0, 4, 2, 6, 1, 5, 3, 7};
    private static final int[] VHF = new int[LENGTH];
    private static final int[] UHF_VOICE = {
        1, 77, 38, 114, 20, 96, 59, 135,
        3, 79, 41, 117, 23, 99, 62, 138,
        5, 81, 44, 120, 26, 102, 65, 141,
        8, 84, 47, 123, 29, 105, 68, 144,
        11, 87, 50, 126, 32, 108, 71, 147,
        14, 90, 53, 129, 35, 111, 74, 150,
        17, 93, 56, 132, 37, 113, 73, 4,
        0, 76, 40, 119, 19, 95, 58, 137,
        151, 80, 42, 115, 24, 100, 60, 133,
        12, 88, 48, 121, 30, 106, 66, 139,
        18, 91, 51, 124, 28, 104, 67, 146,
        10, 89, 52, 131, 34, 110, 70, 149,
        13, 97, 57, 130, 36, 112, 75, 148,
        6, 82, 39, 116, 16, 92, 55, 134,
        2, 78, 43, 122, 22, 98, 61, 140,
        9, 85, 45, 118, 27, 103, 63, 136,
        15, 83, 46, 125, 25, 101, 64, 143,
        7, 86, 49, 128, 31, 107, 69, 142,
        21, 94, 54, 127, 33, 109, 72, 145};
    private static final int[] UHF_DATA = {
        1, 77, 38, 114, 20, 96, 59, 135,
        3, 79, 41, 117, 23, 99, 62, 138,
        5, 81, 44, 120, 26, 102, 65, 141,
        8, 84, 47, 123, 29, 105, 68, 144,
        11, 87, 50, 126, 32, 108, 71, 147,
        14, 90, 53, 129, 35, 111, 74, 150,
        17, 93, 56, 132, 37, 112, 76, 148,
        2, 88, 40, 115, 19, 97, 58, 133,
        4, 75, 43, 118, 22, 100, 61, 136,
        7, 85, 46, 121, 25, 103, 64, 139,
        10, 82, 49, 124, 28, 106, 67, 142,
        13, 91, 52, 127, 31, 109, 73, 145,
        16, 94, 55, 130, 34, 113, 70, 151,
        0, 80, 39, 116, 21, 95, 57, 134,
        6, 78, 42, 119, 24, 98, 60, 137,
        9, 83, 45, 122, 27, 101, 63, 140,
        12, 86, 48, 125, 30, 104, 66, 143,
        15, 89, 51, 128, 33, 107, 69, 146,
        18, 92, 54, 131, 36, 110, 72, 149};
    //UHF differential precoding positions (PRE_COD) where e'(j) = e(j) + e'(j-2), otherwise e'(j) = e(j) + e'(j-1)
    private static final int[] PRE_COD = {7, 10, 13, 16, 19, 22, 25, 28, 31, 34, 37, 40, 43, 46, 49, 52, 55, 58, 61,
        64, 67, 70, 73, 76, 83, 86, 89, 92, 95, 98, 101, 104, 107, 110, 113, 116, 119, 122, 125, 128, 131, 134, 137,
        140, 143, 146, 149};
    private static final int[] PRECODING_DISTANCE = new int[LENGTH];

    static
    {
        for(int j = 0; j < LENGTH; j++)
        {
            VHF[j] = 19 * BIT_REVERSE[j % 8] + (3 * (j / 8)) % 19;
            PRECODING_DISTANCE[j] = 1;
        }

        for(int position: PRE_COD)
        {
            PRECODING_DISTANCE[position] = 2;
        }
    }

    private Interleaver()
    {
    }

    /**
     * Interleaving table K(j) that maps coded bit index j to the interleaved bit index.
     * @param band of the air interface
     * @param voice true for a voice frame, false for a data frame
     * @return table (do not modify)
     */
    public static int[] getTable(Band band, boolean voice)
    {
        if(band == Band.VHF)
        {
            return VHF;
        }

        return voice ? UHF_VOICE : UHF_DATA;
    }

    /**
     * Deinterleaves soft bits: c(j) = e(K(j))
     * @param interleaved soft bits e
     * @param table interleaving table K
     * @param start first coded bit index to deinterleave
     * @param end coded bit index, exclusive
     * @param deinterleaved array to receive the soft coded bits c
     */
    public static void deinterleave(float[] interleaved, int[] table, int start, int end, float[] deinterleaved)
    {
        for(int j = start; j < end; j++)
        {
            deinterleaved[j] = interleaved[table[j]];
        }
    }

    /**
     * UHF differential precoding distance for the interleaved bit index: 2 for the PRE_COD positions, otherwise 1.
     * @param j interleaved bit index 1 - 151
     * @return distance
     */
    public static int getPrecodingDistance(int j)
    {
        return PRECODING_DISTANCE[j];
    }
}
