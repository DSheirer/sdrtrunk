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

package io.github.dsheirer.module.decode.dpmr.sync;

import io.github.dsheirer.dsp.c4fm.DibitSyncDetector;
import io.github.dsheirer.dsp.symbol.Dibit;

/**
 * dPMR frame synchronization patterns (clause 6.1), as the 12 symbol (24 bit) patterns that the sync detectors watch.
 *
 * FS2 (superframe) and FS3 (end frame) are 24-bit patterns.  FS1 (message frame) and FS4 (packet data header) are
 * 48-bit patterns, where FS4 is the symbol-wise complement of FS1: the detectors watch the final 24 bits of each and the
 * message framer verifies the leading 24 bits, so that all patterns have the same length for the symbol processor.
 */
public enum DPMRSyncPattern
{
    FS1(0x75D577L, 0x57FF5FL),
    FS2(0x5FF77DL, 0),
    FS3(0x7DDFF5L, 0),
    FS4(0xDF7FDDL, 0xFD55F5L);

    /**
     * Length of the detected patterns in dibits
     */
    public static final int DIBIT_LENGTH = 12;
    /**
     * Patterns that are watched by the sync detectors
     */
    public static final DPMRSyncPattern[] VALUES = values();

    private final long mPattern;
    private final long mLeadingPattern;
    private final Dibit[] mDibits;
    private final float[] mSymbols;
    private final float mSymbolMean;

    DPMRSyncPattern(long pattern, long leadingPattern)
    {
        mPattern = pattern;
        mLeadingPattern = leadingPattern;
        mDibits = DibitSyncDetector.toDibits(pattern, DIBIT_LENGTH);
        mSymbols = DibitSyncDetector.toSymbols(mDibits);
        float sum = 0;

        for(float symbol : mSymbols)
        {
            sum += symbol;
        }

        mSymbolMean = sum / mSymbols.length;
    }

    /**
     * 24-bit pattern watched by the sync detectors (the final 24 bits of the 48-bit FS1 and FS4 patterns)
     */
    public long getPattern()
    {
        return mPattern;
    }

    /**
     * Indicates if this is a 48-bit pattern with leading 24 bits that precede the detected pattern.
     */
    public boolean hasLeadingPattern()
    {
        return mLeadingPattern != 0;
    }

    /**
     * Leading 24 bits of the 48-bit FS1 and FS4 patterns, or zero for the 24-bit patterns.
     */
    public long getLeadingPattern()
    {
        return mLeadingPattern;
    }

    /**
     * Pattern dibits
     */
    public Dibit[] getDibits()
    {
        return mDibits;
    }

    /**
     * Ideal soft symbols (radians) for the pattern
     */
    public float[] getSymbols()
    {
        return mSymbols;
    }

    /**
     * Mean of the ideal soft symbols.  The dPMR patterns are unbalanced (ie the FS1 pattern has nine positive and three
     * negative symbols), so the sync balance measurement is relative to this mean.
     */
    public float getSymbolMean()
    {
        return mSymbolMean;
    }
}
