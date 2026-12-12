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

package io.github.dsheirer.module.decode.ysf.sync;

import io.github.dsheirer.dsp.c4fm.ISoftC4FMSyncDetector;
import java.util.Arrays;

/**
 * Soft sync detector base: correlates the most recent 20 soft symbols against the sync pattern symbols.
 */
public abstract class YSFSoftSyncDetector extends YSFSyncDetector implements ISoftC4FMSyncDetector
{
    //Symbol buffer holds two copies of the symbols for wrap-free reads, plus padding for 512-bit SIMD reads.
    protected final float[] mSymbols = new float[SYNC_DIBIT_LENGTH * 2 + 12];
    protected int mSymbolPointer = 0;

    /**
     * Resets the symbol buffer
     */
    public void reset()
    {
        Arrays.fill(mSymbols, 0.0f);
        mSymbolPointer = 0;
    }

    /**
     * Calculates the correlation score for the current symbol buffer contents.
     */
    public abstract float calculate();

    @Override
    public float process(float dibitSymbol)
    {
        mSymbols[mSymbolPointer] = dibitSymbol;
        mSymbols[mSymbolPointer + SYNC_DIBIT_LENGTH] = dibitSymbol;
        mSymbolPointer++;
        mSymbolPointer %= SYNC_DIBIT_LENGTH;
        return calculate();
    }

    /**
     * Pattern symbols zero-padded to the length, for SIMD loads beyond the pattern.
     */
    protected float[] getPaddedPatternSymbols(int length)
    {
        return Arrays.copyOf(getPatternSymbols(), length);
    }
}
