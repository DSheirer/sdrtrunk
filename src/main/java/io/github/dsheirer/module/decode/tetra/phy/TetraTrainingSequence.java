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

package io.github.dsheirer.module.decode.tetra.phy;

/**
 * TETRA pi/4-DQPSK training sequences (EN 300 392-2 clause 9.4.4.3 and EN 300 396-2 clause 9.4.3.3)
 */
public enum TetraTrainingSequence
{
    /**
     * Synchronization training sequence (y): synchronization downlink burst and DM synchronization burst
     */
    SYNCHRONIZATION("11000001100111001110100111000001100111"),

    /**
     * Normal training sequence 1 (n): one logical channel in the burst
     */
    NORMAL_1("1101000011101001110100"),

    /**
     * Normal training sequence 2 (p): two logical channels (half slots) in the burst
     */
    NORMAL_2("0111101001000011011110");

    private final boolean[] mBits;
    private final float[] mI;
    private final float[] mQ;

    TetraTrainingSequence(String bits)
    {
        mBits = new boolean[bits.length()];

        for(int x = 0; x < bits.length(); x++)
        {
            mBits[x] = bits.charAt(x) == '1';
        }

        int symbols = bits.length() / 2;
        mI = new float[symbols];
        mQ = new float[symbols];

        for(int x = 0; x < symbols; x++)
        {
            double phase = phase(mBits[2 * x], mBits[2 * x + 1]);
            mI[x] = (float)Math.cos(phase);
            mQ[x] = (float)Math.sin(phase);
        }
    }

    /**
     * Phase transition for the dibit (EN 300 392-2 table 5.1)
     */
    public static double phase(boolean bit1, boolean bit2)
    {
        double magnitude = bit2 ? 3.0 * Math.PI / 4.0 : Math.PI / 4.0;
        return bit1 ? -magnitude : magnitude;
    }

    public boolean[] getBits()
    {
        return mBits;
    }

    /**
     * Number of symbols in the sequence
     */
    public int length()
    {
        return mI.length;
    }

    /**
     * Ideal differential symbol inphase values
     */
    float[] i()
    {
        return mI;
    }

    /**
     * Ideal differential symbol quadrature values
     */
    float[] q()
    {
        return mQ;
    }
}
