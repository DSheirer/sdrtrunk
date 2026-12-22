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

package io.github.dsheirer.module.decode.m17.sync;

import io.github.dsheirer.dsp.c4fm.DibitSyncDetector;
import io.github.dsheirer.dsp.symbol.Dibit;

/**
 * M17 frame sync patterns: 16 bits (8 symbols), all of them outer (+/-3) symbols.  The stream pattern is the inverse of
 * the link setup pattern and the BERT pattern is the inverse of the packet pattern.
 */
public enum M17SyncPattern
{
    LINK_SETUP(0x55F7),
    STREAM(0xFF5D),
    PACKET(0x75FF),
    BERT(0xDF55);

    public static final int DIBIT_LENGTH = 8;
    /**
     * Repeats throughout the end of transmission marker.  The symbol processor doesn't detect this pattern, the framer
     * checks for it where the next sync is expected.
     */
    public static final int END_OF_TRANSMISSION = 0x555D;
    public static final M17SyncPattern[] VALUES = values();

    private final int mPattern;
    private final Dibit[] mDibits;
    private final float[] mSymbols;
    private final float mWaveformMean;

    M17SyncPattern(int pattern)
    {
        mPattern = pattern;
        mDibits = DibitSyncDetector.toDibits(pattern, DIBIT_LENGTH);
        mSymbols = DibitSyncDetector.toSymbols(mDibits);
        float sum = 0;

        for(float symbol: mSymbols)
        {
            sum += symbol;
        }

        //The balance measurement spans the first to the final symbol centers, so the end symbols count for half
        mWaveformMean = (sum - (mSymbols[0] + mSymbols[DIBIT_LENGTH - 1]) / 2) / (DIBIT_LENGTH - 1);
    }

    /**
     * 16-bit pattern
     */
    public int getPattern()
    {
        return mPattern;
    }

    /**
     * Pattern dibits
     */
    public Dibit[] getDibits()
    {
        return mDibits;
    }

    /**
     * Ideal soft symbols (radians)
     */
    public float[] getSymbols()
    {
        return mSymbols;
    }

    /**
     * Mean of the ideal waveform from the first to the final symbol of the pattern.  The patterns are unbalanced, so
     * the balance measured at a sync detection is relative to this mean.
     */
    public float getWaveformMean()
    {
        return mWaveformMean;
    }

    /**
     * Count of bits that differ from the pattern
     * @param value 16 bits
     */
    public int getBitErrors(int value)
    {
        return Integer.bitCount((value ^ mPattern) & 0xFFFF);
    }

    /**
     * Closest pattern to the value
     */
    public static M17SyncPattern closest(int value)
    {
        M17SyncPattern closest = LINK_SETUP;

        for(M17SyncPattern pattern: VALUES)
        {
            if(pattern.getBitErrors(value) < closest.getBitErrors(value))
            {
                closest = pattern;
            }
        }

        return closest;
    }
}
