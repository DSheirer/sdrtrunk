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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.edacs.message.ea.BCH_40_28_EDACS;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * EDACS control channel message framer.  Detects the 48-bit sync pattern in a stream of soft symbols and creates a
 * message from the 240 symbols that follow it.
 *
 * Framing:
 * <ul>
 *     <li>The sync pattern is 0x555557125555, or its inverse when the polarity of the symbols is inverted, with up to
 *     4 bit errors.  Each sync detection starts a frame, so frames can overlap while they are being read.</li>
 *     <li>Control channel frames are sent back to back.  After a valid message, a frame is also started at each of
 *     the next 4 frame positions that has no sync detection, as long as the sync at that position is within 12 bit
 *     errors.  That limit rejects positions that are a symbol off after a timing slip.</li>
 * </ul>
 *
 * Decoding:
 * <ul>
 *     <li>Each word is sent three times, the second copy inverted.  The three soft copies of each bit are added.  Soft
 *     symbols are clipped to +/-1 first, so that an FM click in one copy does not outvote the other two.</li>
 *     <li>A word that fails the BCH parity check is corrected (up to 2 bit errors) only when the frame came from a sync
 *     detection, every corrected bit is among the 6 least reliable bits of the word and no more than 9 of the word's
 *     bits are unreliable (a combined value below 1, from 3 copies of up to 1 each).  Words with more unreliable bits
 *     than that are mostly words with more errors than the code can correct, which correction turns into another
 *     valid word.  Frames from the flywheel are not corrected: a frame a symbol off can be corrected into a valid
 *     message.</li>
 *     <li>A valid message is held for a few symbols, and a better one from an overlapping frame (fewer corrected
 *     bits, then fewer copy bits that disagree with the decoded bits) replaces it.</li>
 * </ul>
 */
public class EDACSMessageFramer
{
    private static final long SYNC = 0x555557125555L;
    private static final int SYNC_LENGTH = 48;
    private static final int FRAME_LENGTH = EDACSControlMessage.FRAME_LENGTH;
    private static final int FRAME_PERIOD = SYNC_LENGTH + FRAME_LENGTH;
    private static final int WORD_LENGTH = BCH_40_28_EDACS.CODEWORD_LENGTH;
    private static final int WORD_SPACING = WORD_LENGTH * 3;
    private static final int SYNC_MAXIMUM_BIT_ERRORS = 4;
    private static final int FLYWHEEL_FRAMES = 4;
    private static final int FLYWHEEL_SYNC_MAXIMUM_BIT_ERRORS = 12;
    private static final int CORRECTION_LEAST_RELIABLE_BITS = 6;
    private static final int CORRECTION_MAXIMUM_UNRELIABLE_BITS = 9;
    private static final float UNRELIABLE_BIT = 1.0f;

    /**
     * Symbols that a valid message is held for, while overlapping frames that started within a few symbols of it
     * complete.
     */
    private static final int CANDIDATE_HOLD_SYMBOLS = 6;

    private LongSupplier mTimestampSupplier = System::currentTimeMillis;
    private final Addressing mAddressing;
    private final boolean mEsk;
    private final float[] mSyncPattern = new float[SYNC_LENGTH];
    private final float[] mRecentSymbols = new float[SYNC_LENGTH];
    private final List<Frame> mFrames = new ArrayList<>();
    private int mRecentPointer;
    private long mSymbolCount;
    private long mLastFrameStart = Long.MIN_VALUE / 2;
    private long mLastValidFrameStart = -1;
    private boolean mLastValidInverted;
    private EDACSControlMessage mCandidate;
    private Frame mCandidateFrame;
    private int mCandidateScore;
    private long mCandidateSymbolCount;

    /**
     * Constructs an instance
     * @param addressing of the system
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSMessageFramer(Addressing addressing, boolean esk)
    {
        mAddressing = addressing;
        mEsk = esk;

        //Bit domain: a one bit is +1
        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            mSyncPattern[x] = ((SYNC >> (SYNC_LENGTH - 1 - x)) & 1) == 1 ? 1f : -1f;
        }
    }

    /**
     * Sets the source of message timestamps.  Defaults to the current time.
     */
    public void setTimestampSupplier(LongSupplier timestampSupplier)
    {
        mTimestampSupplier = timestampSupplier;
    }

    /**
     * Processes a symbol.
     * @param symbol soft value, nominally +1 for a positive and -1 for a negative frequency deviation
     * @return a valid message that is ready to send, or null.
     */
    public EDACSControlMessage process(float symbol)
    {
        EDACSControlMessage message = null;

        if(mCandidate != null && mSymbolCount - mCandidateSymbolCount > CANDIDATE_HOLD_SYMBOLS)
        {
            message = sendCandidate();
        }

        //A negative frequency deviation is a one bit
        float bit = -Math.clamp(symbol, -1f, 1f);
        mSymbolCount++;
        mRecentSymbols[mRecentPointer] = bit;
        mRecentPointer = (mRecentPointer + 1) % SYNC_LENGTH;

        Iterator<Frame> iterator = mFrames.iterator();

        while(iterator.hasNext())
        {
            Frame frame = iterator.next();

            if(frame.add(bit))
            {
                iterator.remove();
                decode(frame);
            }
        }

        int errors = getSyncBitErrors();

        if(errors <= SYNC_MAXIMUM_BIT_ERRORS)
        {
            start(false, false);
        }
        else if(SYNC_LENGTH - errors <= SYNC_MAXIMUM_BIT_ERRORS)
        {
            start(true, false);
        }
        else if(mLastValidFrameStart >= 0)
        {
            long symbolsSinceValid = mSymbolCount - mLastValidFrameStart;
            int polarityErrors = mLastValidInverted ? SYNC_LENGTH - errors : errors;

            if(symbolsSinceValid % FRAME_PERIOD == 0 && symbolsSinceValid <= (long)FRAME_PERIOD * FLYWHEEL_FRAMES &&
                mSymbolCount - mLastFrameStart > CANDIDATE_HOLD_SYMBOLS / 2 &&
                polarityErrors <= FLYWHEEL_SYNC_MAXIMUM_BIT_ERRORS)
            {
                start(mLastValidInverted, true);
            }
        }

        return message;
    }

    /**
     * Counts the bit errors between the most recent 48 symbols and the sync pattern.
     */
    private int getSyncBitErrors()
    {
        int errors = 0;

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            if((mRecentSymbols[(mRecentPointer + x) % SYNC_LENGTH] > 0) != (mSyncPattern[x] > 0))
            {
                errors++;
            }
        }

        return errors;
    }

    /**
     * Starts a frame with the next symbol.
     * @param inverted polarity of the sync pattern
     * @param flywheel true if the frame is started at an expected frame position, rather than by a sync detection
     */
    private void start(boolean inverted, boolean flywheel)
    {
        mFrames.add(new Frame(inverted, mSymbolCount, flywheel));
        mLastFrameStart = mSymbolCount;
    }

    /**
     * Decodes a complete frame and keeps the message as the candidate to send if it is valid and better than the
     * current candidate.
     */
    private void decode(Frame frame)
    {
        CorrectedBinaryMessage bits = new CorrectedBinaryMessage(FRAME_LENGTH);
        int corrected = 0;
        int disagree = 0;
        float[] sums = new float[WORD_LENGTH];

        for(int word = 0; word < 2; word++)
        {
            int first = word * WORD_SPACING;
            long codeword = 0;

            for(int x = 0; x < WORD_LENGTH; x++)
            {
                sums[x] = frame.get(first + x) - frame.get(first + x + WORD_LENGTH) +
                    frame.get(first + x + 2 * WORD_LENGTH);
                codeword = (codeword << 1) | (sums[x] > 0 ? 1 : 0);
            }

            long errors = BCH_40_28_EDACS.getErrorPattern(codeword);

            if(errors > 0 && !frame.mFlywheel && isCorrectable(errors, sums))
            {
                codeword ^= errors;
                corrected += Long.bitCount(errors);
            }

            //Write the decoded bit to all three copies, which the message's majority vote then agrees with
            for(int x = 0; x < WORD_LENGTH; x++)
            {
                boolean one = ((codeword >> (WORD_LENGTH - 1 - x)) & 1) == 1;
                int index = first + x;

                if((frame.get(index) > 0) != one)
                {
                    disagree++;
                }

                if((frame.get(index + WORD_LENGTH) > 0) == one)
                {
                    disagree++;
                }

                if((frame.get(index + 2 * WORD_LENGTH) > 0) != one)
                {
                    disagree++;
                }

                if(one)
                {
                    bits.set(index);
                    bits.set(index + 2 * WORD_LENGTH);
                }
                else
                {
                    bits.set(index + WORD_LENGTH);
                }
            }
        }

        EDACSControlMessage message = EDACSMessageFactory.create(bits, mAddressing, mEsk,
            mTimestampSupplier.getAsLong());

        if(message.isValid())
        {
            message.getMessage().setCorrectedBitCount(disagree);
            int score = corrected * 10000 + disagree;

            if(mCandidate == null)
            {
                mCandidateSymbolCount = mSymbolCount;
            }

            if(mCandidate == null || score < mCandidateScore)
            {
                mCandidate = message;
                mCandidateFrame = frame;
                mCandidateScore = score;
            }
        }
    }

    /**
     * Indicates if a correction of the word's bit errors is reliable enough to accept.
     * @param errors pattern of the bit errors to correct
     * @param sums of the three copies of each bit of the word
     * @return true if every corrected bit is among the least reliable bits and the word has few unreliable bits.
     */
    static boolean isCorrectable(long errors, float[] sums)
    {
        float[] reliability = new float[WORD_LENGTH];
        int unreliable = 0;

        for(int x = 0; x < WORD_LENGTH; x++)
        {
            reliability[x] = Math.abs(sums[x]);

            if(reliability[x] < UNRELIABLE_BIT)
            {
                unreliable++;
            }
        }

        if(unreliable > CORRECTION_MAXIMUM_UNRELIABLE_BITS)
        {
            return false;
        }

        float[] sorted = reliability.clone();
        Arrays.sort(sorted);
        float limit = sorted[CORRECTION_LEAST_RELIABLE_BITS - 1];

        for(int x = 0; x < WORD_LENGTH; x++)
        {
            if((errors & (1L << (WORD_LENGTH - 1 - x))) != 0 && reliability[x] > limit)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Sends the candidate message and records its frame as the reference for the flywheel.
     */
    private EDACSControlMessage sendCandidate()
    {
        EDACSControlMessage message = mCandidate;
        mLastValidFrameStart = mCandidateFrame.mStart;
        mLastValidInverted = mCandidateFrame.mInverted;
        mCandidate = null;
        mCandidateFrame = null;
        return message;
    }

    /**
     * Soft symbols of a frame that is being read, in the bit domain with the polarity corrected.
     */
    private static class Frame
    {
        private final float[] mSymbols = new float[FRAME_LENGTH];
        private final boolean mInverted;
        private final long mStart;
        private final boolean mFlywheel;
        private int mPointer;

        Frame(boolean inverted, long start, boolean flywheel)
        {
            mInverted = inverted;
            mStart = start;
            mFlywheel = flywheel;
        }

        /**
         * Adds a symbol.
         * @return true if the frame is complete
         */
        boolean add(float bit)
        {
            mSymbols[mPointer++] = mInverted ? -bit : bit;
            return mPointer == FRAME_LENGTH;
        }

        float get(int index)
        {
            return mSymbols[index];
        }
    }
}
