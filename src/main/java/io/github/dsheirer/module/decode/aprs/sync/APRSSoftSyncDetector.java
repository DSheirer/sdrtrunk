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

package io.github.dsheirer.module.decode.aprs.sync;

import java.util.Arrays;

/**
 * Soft sync detector base for the HDLC flag (0x7E, 01111110) that delimits AX.25 frames.  Correlates the most recent 8
 * soft bits against the flag.
 *
 * The detector operates on soft bits after NRZI decoding, so it doesn't depend on the polarity of the tones: a flag is
 * a tone transition, six symbols without a transition and another transition.  The soft bits are normalized and limited
 * to +/- 1.0, so that a perfect flag scores 8.0, a flag with a single strong bit error scores 6.0, and a weak
 * (uncertain) bit costs less than a strong bit error.
 */
public abstract class APRSSoftSyncDetector
{
    /**
     * Number of soft bits in the sync pattern
     */
    public static final int SYNC_LENGTH = 8;

    /**
     * Score of an error free flag
     */
    public static final float MAXIMUM_SCORE = SYNC_LENGTH;

    /**
     * HDLC flag: positive is a 1 bit (no tone transition) and negative is a 0 bit (tone transition).
     */
    private static final float[] PATTERN = {-1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, -1.0f};

    //Buffer holds two copies of the soft bits for wrap-free reads, plus padding for 512-bit SIMD reads.
    protected final float[] mSymbols = new float[SYNC_LENGTH * 2 + 16];
    protected int mSymbolPointer = 0;

    /**
     * Calculates the correlation score for the current buffer contents.
     */
    public abstract float calculate();

    /**
     * Processes the soft bit and calculates the correlation of the most recent soft bits.
     * @param softBit after NRZI decoding: positive for a 1 bit and negative for a 0 bit, limited to +/- 1.0
     * @return correlation score, up to 8.0
     */
    public float process(float softBit)
    {
        mSymbols[mSymbolPointer] = softBit;
        mSymbols[mSymbolPointer + SYNC_LENGTH] = softBit;
        mSymbolPointer = (mSymbolPointer + 1) % SYNC_LENGTH;
        return calculate();
    }

    /**
     * Resets the soft bit buffer
     */
    public void reset()
    {
        Arrays.fill(mSymbols, 0.0f);
        mSymbolPointer = 0;
    }

    /**
     * Sync pattern, zero padded to the length for SIMD loads that are wider than the pattern.
     * @param length of the array, at least the sync length
     */
    protected static float[] getPattern(int length)
    {
        return Arrays.copyOf(PATTERN, length);
    }

    /**
     * NRZI decodes a pair of consecutive soft symbols to a soft bit: a 1 bit is the absence of a tone transition.  The
     * bit is only as reliable as the weaker of the two symbols.
     * @param previous soft symbol
     * @param current soft symbol
     * @return soft bit, positive for a 1 bit
     */
    public static float decodeNRZI(float previous, float current)
    {
        float magnitude = Math.min(Math.abs(previous), Math.abs(current));
        return (previous > 0) == (current > 0) ? magnitude : -magnitude;
    }
}
