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

package io.github.dsheirer.module.analyze;

/** Synchronization and frame checks for digital voice and railroad telemetry. */
final class DigitalFramer
{
    private DigitalFramer()
    {
    }

    /** D-STAR DV: slow data sync after a 660-bit radio header and every 21 voice frames thereafter. */
    static class DStar implements DataFramer
    {
        private static final int HEADER = 0x557650;
        private static final int DATA = 0xAAB468;
        private static final int MASK = 0xFFFFFF;
        private int mBits;
        private long mPosition;
        private long mExpected;
        private int mPolarity;

        @Override
        public String receive(int symbol)
        {
            mPosition++;
            mBits = ((mBits << 1) | symbol) & MASK;
            if(mBits == HEADER || mBits == (HEADER ^ MASK))
            {
                mPolarity = mBits ^ HEADER;
                mExpected = mPosition + 660 + 96;
            }
            else if(mBits == DATA || mBits == (DATA ^ MASK))
            {
                boolean match = mPosition == mExpected && (mBits ^ DATA) == mPolarity;
                mExpected = mPosition + 21 * 96;
                mPolarity = mBits ^ DATA;
                if(match)
                {
                    return "DV frame synchronization";
                }
            }
            return null;
        }
    }

    /**
     * M17 uses eight outer symbols for sync. A single sync is ambiguous. Track every possible
     * alignment and require three compatible syncs separated by exactly 192 symbols. Reversing
     * polarity swaps LSF/stream and packet/BERT, so do not infer payload type from the sync.
     */
    static class M17 implements DataFramer
    {
        private static final int LSF = 0x55F7;
        private static final int STREAM = 0xFF5D;
        private static final int PACKET = 0x75FF;
        private static final int BERT = 0xDF55;
        private final int[] mPrevious = new int[192];
        private final int[] mRuns = new int[192];
        private int mIndex;
        private int mBits;
        private long mInner;

        @Override
        public String receive(int symbol)
        {
            mBits = ((mBits << 2) | symbol) & 0xFFFF;
            mInner = (mInner << 1) | (1 - (symbol & 1));
            int previous = mPrevious[mIndex];
            int run = 0;

            if(mBits == LSF || mBits == STREAM || mBits == PACKET || mBits == BERT)
            {
                //The intervening 4FSK data must also contain inner symbols. This excludes binary FSK.
                boolean compatible = previous == mBits || previous == LSF && (mBits == STREAM || mBits == PACKET) ||
                    previous == STREAM && (mBits == LSF || mBits == BERT);
                run = compatible && Long.bitCount(mInner) >= 8 ? mRuns[mIndex] + 1 : 1;
            }
            mPrevious[mIndex] = mBits;
            mRuns[mIndex] = run;
            mIndex = (mIndex + 1) % mRuns.length;
            return run >= 3 ? "9600 bps, 40 ms frame synchronization" : null;
        }
    }

    /** AAR S-9152: 17-bit synchronization followed by 45 data bits and 18 BCH check bits. */
    static class Rail implements DataFramer
    {
        private static final int SYNC = 0x15712;
        private static final int MASK = 0x1FFFF;
        private int mSync;
        private long mWord;
        private int mRemaining = 80;

        @Override
        public String receive(int symbol)
        {
            //Slide an 80-bit window, retaining the sync separately. Both tone polarities are possible.
            mSync = ((mSync << 1) | (int)(mWord >>> 62)) & MASK;
            mWord = ((mWord << 1) | symbol) & Long.MAX_VALUE;
            if(mRemaining > 0 && --mRemaining > 0)
            {
                return null;
            }
            if(mSync == SYNC || mSync == (SYNC ^ MASK))
            {
                long word = mSync == SYNC ? mWord : mWord ^ Long.MAX_VALUE;
                //Data is transmitted least significant bit first, check field most significant first.
                long dividend = (Long.reverse(word >>> 18) >>> 1) | (word & 0x3FFFF);
                for(int bit = 62; bit >= 18; bit--)
                {
                    if((dividend & (1L << bit)) != 0)
                    {
                        dividend ^= 0x79A0FL << (bit - 18);
                    }
                }
                if(dividend == 0x2B770)
                {
                    return "AAR S-9152, valid BCH";
                }
            }
            return null;
        }
    }
}
