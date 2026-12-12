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

import io.github.dsheirer.dsp.symbol.Dibit;

/**
 * Hard (dibit decision) sync pattern matcher, used by the message framer to identify and verify sync patterns from
 * the received dibits.
 */
public class DPMRHardSyncDetector
{
    private static final long MASK = 0xFFFFFFL;
    private long mValue;
    private long mPreviousValue;

    /**
     * Processes the dibit into the 24-bit (12 dibit) shift registers.
     */
    public void process(Dibit dibit)
    {
        mPreviousValue = ((mPreviousValue << 2) | (mValue >> 22)) & MASK;
        mValue = ((mValue << 2) | dibit.getValue()) & MASK;
    }

    /**
     * Bit errors between the most recent 12 dibits and the pattern.  For the 48-bit FS1 and FS4 patterns, the bit
     * errors of the preceding 12 dibits against the leading pattern are included.
     */
    public int getBitErrors(DPMRSyncPattern pattern)
    {
        int errors = Long.bitCount(mValue ^ pattern.getPattern());

        if(pattern.hasLeadingPattern())
        {
            errors += Long.bitCount(mPreviousValue ^ pattern.getLeadingPattern());
        }

        return errors;
    }

    /**
     * Sync pattern with the fewest bit errors against the most recent dibits, when within the threshold.
     * @param maxBitErrors allowed for 24-bit patterns (doubled for the 48-bit patterns)
     * @return matching pattern or null.
     */
    public DPMRSyncPattern getBestMatch(int maxBitErrors)
    {
        DPMRSyncPattern best = null;
        float bestRatio = Float.MAX_VALUE;

        for(DPMRSyncPattern pattern : DPMRSyncPattern.VALUES)
        {
            int errors = getBitErrors(pattern);
            int threshold = pattern.hasLeadingPattern() ? maxBitErrors * 2 : maxBitErrors;
            float ratio = errors / (float)(pattern.hasLeadingPattern() ? 2 : 1);

            if(errors <= threshold && ratio < bestRatio)
            {
                bestRatio = ratio;
                best = pattern;
            }
        }

        return best;
    }

    /**
     * Resets the shift registers
     */
    public void reset()
    {
        mValue = 0;
        mPreviousValue = 0;
    }
}
