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
 * TETRA operating mode, which determines the burst structure
 */
public enum TetraMode
{
    /**
     * Trunked Mode Operation (V+D) downlink: continuous bursts from a base station (EN 300 392-2 clause 9)
     */
    TMO("Trunked (Base Station Downlink)", 510, 122),

    /**
     * Direct Mode Operation: discontinuous bursts between mobiles (EN 300 396-2 clause 9)
     */
    DMO("Direct Mode (DMO)", 470, 115);

    private final String mLabel;
    private final int mBurstBitLength;
    private final int mNormalTrainingSymbol;

    TetraMode(String label, int burstBitLength, int normalTrainingSymbol)
    {
        mLabel = label;
        mBurstBitLength = burstBitLength;
        mNormalTrainingSymbol = normalTrainingSymbol;
    }

    /**
     * Number of modulation bits in a normal or synchronization burst
     */
    public int getBurstBitLength()
    {
        return mBurstBitLength;
    }

    /**
     * Symbol index (0-based) within the burst of the first symbol of the normal training sequence
     */
    public int getNormalTrainingSymbol()
    {
        return mNormalTrainingSymbol;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
