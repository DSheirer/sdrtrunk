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
package io.github.dsheirer.module.decode.mpt1327;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IBinarySymbolProcessor;
import io.github.dsheirer.bits.SyncPattern;
import io.github.dsheirer.edac.CRC;
import io.github.dsheirer.edac.CRCFleetsync;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * MPT-1327 message framer.
 *
 * Control channel: the forward control channel transmits continuously in 128-bit slots, so after a sync is detected,
 * the next sync is expected 128 bits later.  The framer acquires on an exact sync pattern match and, once locked,
 * accepts the sync at the expected position (within +/- 1 bit, to follow a symbol timing slip) with up to 2 bit
 * errors.  When there is no sync at the expected position, the framer coasts in 64-bit codeword steps (the slot may
 * hold appended data codewords, or the sync may have too many bit errors) for up to 4 codewords before losing lock.
 *
 * Bits that aren't accounted for by a message are reported as a sync loss, before the next message: the bits from the
 * end of a message's slot (or the start of the stream) to the start of the next sync.  The slot of a message with
 * appended data codewords (HEAD+1 .. HEAD+4) is extended by 64 bits per data codeword.  Messages are dispatched a
 * fixed 350 bits after their sync starts, and a sync loss 128 bits (one slot) earlier than the message that follows
 * it, so that the bits processed between consecutive dispatches are the slot (128) or the sync loss bit count.
 *
 * Traffic channel: messages are framed on an exact sync pattern match, without bit errors or flywheel, as before.
 *
 * Each framed message is 350 bits: the ideal sync pattern followed by the 330 bits that follow the sync.
 *
 * Soft decision repair: when bits are provided with soft values, each 64-bit codeword of a framed message that fails
 * its CRC, and that can't be corrected as a single bit error, is repaired by flipping combinations of its least
 * reliable bits (Chase decoding) until the CRC passes, choosing the least reliable combination that passes.
 */
public class MPT1327MessageFramer implements IBinarySymbolProcessor
{
    public static final int MAX_SYNC_BIT_ERRORS = 2;
    public static final int SYNC_WINDOW = 1;
    public static final int MAX_COAST_CODEWORDS = 4;
    private static final int SYNC_LENGTH = 20;
    private static final int SLOT_LENGTH = 128;
    private static final int CODEWORD_LENGTH = 64;
    private static final int SYNC_MASK = (1 << SYNC_LENGTH) - 1;
    private static final int HISTORY_LENGTH = 1024;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;
    private static final int SYNC_LOSS_DISPATCH_DELAY = MPT1327Decoder.MESSAGE_LENGTH - SLOT_LENGTH;
    /* Number of least reliable bits of a codeword to flip in combination for a soft decision repair */
    public static final int REPAIR_BITS = 4;
    private static final int CODEWORD_COUNT = 5;

    private final boolean[] mControlPattern;
    private final boolean[] mTrafficPattern;
    private final int mControlSync;
    private final int mTrafficSync;
    private final boolean[] mHistory = new boolean[HISTORY_LENGTH];
    private final float[] mReliability = new float[HISTORY_LENGTH];
    private int mRepairedCodewords;
    private final List<Pending> mPending = new ArrayList<>();
    private Listener<CorrectedBinaryMessage> mMessageListener;
    private IntConsumer mSyncLossListener;
    private long mBitCount;
    private int mSyncRegister;
    private boolean mLocked;
    private long mExpectedSyncStart;
    private long mBestSyncStart;
    private int mBestSyncErrors;
    private int mCoastCodewords;
    private long mLastControlSyncStart;
    private long mAccountedEnd;

    /**
     * Constructs an instance
     * @param sync pattern variant of the system
     */
    public MPT1327MessageFramer(Sync sync)
    {
        mControlPattern = sync.getControlSyncPattern().getPattern();
        mTrafficPattern = sync.getTrafficSyncPattern().getPattern();
        mControlSync = toInt(sync.getControlSyncPattern());
        mTrafficSync = toInt(sync.getTrafficSyncPattern());
        reset();
    }

    private static int toInt(SyncPattern pattern)
    {
        int value = 0;

        for(boolean bit : pattern.getPattern())
        {
            value = (value << 1) | (bit ? 1 : 0);
        }

        return value;
    }

    /**
     * Sets the listener for framed messages.
     */
    public void setMessageListener(Listener<CorrectedBinaryMessage> listener)
    {
        mMessageListener = listener;
    }

    /**
     * Sets the listener for sync loss bit counts, notified ahead of the message that follows the sync loss.
     */
    public void setSyncLossListener(IntConsumer listener)
    {
        mSyncLossListener = listener;
    }

    /**
     * Resets the framer to search for an exact sync.
     */
    public void reset()
    {
        mPending.clear();
        mRepairedCodewords = 0;
        mBitCount = 0;
        mSyncRegister = 0;
        mLocked = false;
        mLastControlSyncStart = -1;
        mAccountedEnd = 0;
        resetBestSync();
    }

    private void resetBestSync()
    {
        mBestSyncStart = -1;
        mBestSyncErrors = Integer.MAX_VALUE;
    }

    @Override
    public void process(boolean bit)
    {
        process(bit, Float.NaN);
    }

    /**
     * Processes a bit with its soft value.  The magnitude of the soft value is the bit reliability, used to repair a
     * codeword that fails its CRC check.
     * @param bit hard decision
     * @param soft value, or NaN when not available
     */
    public void process(boolean bit, float soft)
    {
        mReliability[(int)(mBitCount & HISTORY_MASK)] = Math.abs(soft);
        mHistory[(int)(mBitCount & HISTORY_MASK)] = bit;
        mBitCount++;
        mSyncRegister = ((mSyncRegister << 1) | (bit ? 1 : 0)) & SYNC_MASK;

        if(mBitCount >= SYNC_LENGTH)
        {
            long syncStart = mBitCount - SYNC_LENGTH;

            if(mSyncRegister == mTrafficSync)
            {
                mPending.add(new Pending(syncStart + MPT1327Decoder.MESSAGE_LENGTH, syncStart, mTrafficPattern, 0));
            }

            processControlSync(syncStart, Integer.bitCount(mSyncRegister ^ mControlSync));
        }

        if(!mPending.isEmpty())
        {
            dispatchPending();
        }
    }

    /**
     * Control channel sync detection: an exact match acquires (or re-anchors) and a match with bit errors is accepted
     * at the expected position while locked.
     * @param syncStart bit position of the start of the candidate sync
     * @param bitErrors between the candidate and the control sync pattern
     */
    private void processControlSync(long syncStart, int bitErrors)
    {
        if(mLocked && syncStart >= mExpectedSyncStart - SYNC_WINDOW && syncStart <= mExpectedSyncStart + SYNC_WINDOW)
        {
            //Best candidate in the window, preferring the expected position for a tie
            if(bitErrors < mBestSyncErrors || (bitErrors == mBestSyncErrors && syncStart == mExpectedSyncStart))
            {
                mBestSyncStart = syncStart;
                mBestSyncErrors = bitErrors;
            }

            if(syncStart == mExpectedSyncStart + SYNC_WINDOW)
            {
                if(mBestSyncErrors <= MAX_SYNC_BIT_ERRORS)
                {
                    acceptControlSync(mBestSyncStart);
                }
                else if(mCoastCodewords < MAX_COAST_CODEWORDS)
                {
                    mCoastCodewords++;
                    mExpectedSyncStart += CODEWORD_LENGTH;
                    resetBestSync();
                }
                else
                {
                    mLocked = false;
                    resetBestSync();
                }
            }
        }
        else if(bitErrors == 0)
        {
            acceptControlSync(syncStart);
        }
    }

    /**
     * Accepts a control channel sync: frames the message that starts at the sync and accounts for any bits between
     * the end of the previous message's slot and this sync.
     */
    private void acceptControlSync(long syncStart)
    {
        if(mLastControlSyncStart >= 0)
        {
            mAccountedEnd = mLastControlSyncStart + SLOT_LENGTH +
                (long)CODEWORD_LENGTH * getAppendedCodewords(mLastControlSyncStart);
        }

        int syncLoss = (int)Math.min(Integer.MAX_VALUE, Math.max(0, syncStart - mAccountedEnd));

        if(syncLoss > 0)
        {
            mPending.add(new Pending(syncStart + SYNC_LOSS_DISPATCH_DELAY, -1, null, syncLoss));
        }

        mPending.add(new Pending(syncStart + MPT1327Decoder.MESSAGE_LENGTH, syncStart, mControlPattern, 0));
        mLastControlSyncStart = syncStart;
        mAccountedEnd = Math.max(mAccountedEnd, syncStart);
        mLocked = true;
        mExpectedSyncStart = syncStart + SLOT_LENGTH;
        mCoastCodewords = 0;
        resetBestSync();
    }

    /**
     * Number of data codewords appended to the address codeword of the control channel message that starts at the
     * sync position, when the address codeword is still in the bit history and passes its CRC check.
     */
    private int getAppendedCodewords(long syncStart)
    {
        if(mBitCount - syncStart > HISTORY_LENGTH)
        {
            return 0;
        }

        //The address codeword follows the sync
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(MPT1327Decoder.MESSAGE_LENGTH);

        for(int x = 0; x < SYNC_LENGTH + CODEWORD_LENGTH; x++)
        {
            message.set(x, mHistory[(int)((syncStart + x) & HISTORY_MASK)]);
        }

        MPT1327Message mpt = new MPT1327Message(message, 0);

        if(mpt.isValid())
        {
            return switch(mpt.getMessageType())
            {
                case HEAD_PLUS1 -> 1;
                case HEAD_PLUS2 -> 2;
                case HEAD_PLUS3 -> 3;
                case HEAD_PLUS4 -> 4;
                default -> 0;
            };
        }

        return 0;
    }

    /**
     * Dispatches each pending sync loss and message that is due, in the order they were added.
     */
    private void dispatchPending()
    {
        Iterator<Pending> it = mPending.iterator();

        while(it.hasNext())
        {
            Pending pending = it.next();

            if(pending.dispatchAt() <= mBitCount)
            {
                it.remove();

                if(pending.pattern() == null)
                {
                    if(mSyncLossListener != null)
                    {
                        mSyncLossListener.accept(pending.syncLoss());
                    }
                }
                else if(mMessageListener != null)
                {
                    CorrectedBinaryMessage message = new CorrectedBinaryMessage(MPT1327Decoder.MESSAGE_LENGTH);

                    for(int x = 0; x < MPT1327Decoder.MESSAGE_LENGTH; x++)
                    {
                        message.set(x, x < SYNC_LENGTH ? pending.pattern()[x] :
                            mHistory[(int)((pending.syncStart() + x) & HISTORY_MASK)]);
                    }

                    message.setPointer(MPT1327Decoder.MESSAGE_LENGTH);
                    repair(message, pending.syncStart());
                    mMessageListener.receive(message);
                }
            }
        }
    }

    /**
     * Number of codewords repaired with soft decisions since construction or reset, for diagnostics.
     */
    public int getRepairedCodewords()
    {
        return mRepairedCodewords;
    }

    /**
     * Repairs each codeword of the message that fails its CRC check and that isn't correctable as a single bit error,
     * by flipping combinations of its least reliable bits.
     * @param message to repair
     * @param syncStart bit position of the start of the message sync, to look up the bit reliabilities
     */
    private void repair(CorrectedBinaryMessage message, long syncStart)
    {
        for(int codeword = 0; codeword < CODEWORD_COUNT; codeword++)
        {
            int start = SYNC_LENGTH + codeword * CODEWORD_LENGTH;
            BitSet bits = message.get(start, start + CODEWORD_LENGTH);

            if(CRCFleetsync.check(bits) == CRC.PASSED || CRCFleetsync.findBitErrors(bits) != null)
            {
                continue;
            }

            //Least reliable bit positions of the codeword, least reliable first
            int[] positions = new int[REPAIR_BITS];
            float[] reliabilities = new float[REPAIR_BITS];
            java.util.Arrays.fill(reliabilities, Float.MAX_VALUE);

            for(int x = 0; x < CODEWORD_LENGTH; x++)
            {
                float reliability = mReliability[(int)((syncStart + start + x) & HISTORY_MASK)];

                if(Float.isNaN(reliability))
                {
                    return; //No soft values
                }

                for(int y = 0; y < REPAIR_BITS; y++)
                {
                    if(reliability < reliabilities[y])
                    {
                        System.arraycopy(positions, y, positions, y + 1, REPAIR_BITS - y - 1);
                        System.arraycopy(reliabilities, y, reliabilities, y + 1, REPAIR_BITS - y - 1);
                        positions[y] = x;
                        reliabilities[y] = reliability;
                        break;
                    }
                }
            }

            int bestPattern = 0;
            float bestCost = Float.MAX_VALUE;

            for(int pattern = 1; pattern < (1 << REPAIR_BITS); pattern++)
            {
                float cost = 0;

                for(int y = 0; y < REPAIR_BITS; y++)
                {
                    if((pattern & (1 << y)) != 0)
                    {
                        bits.flip(positions[y]);
                        cost += reliabilities[y];
                    }
                }

                if(cost < bestCost && CRCFleetsync.check(bits) == CRC.PASSED)
                {
                    bestPattern = pattern;
                    bestCost = cost;
                }

                for(int y = 0; y < REPAIR_BITS; y++)
                {
                    if((pattern & (1 << y)) != 0)
                    {
                        bits.flip(positions[y]);
                    }
                }
            }

            if(bestPattern != 0)
            {
                for(int y = 0; y < REPAIR_BITS; y++)
                {
                    if((bestPattern & (1 << y)) != 0)
                    {
                        message.flip(start + positions[y]);
                    }
                }

                mRepairedCodewords++;
            }
        }
    }

    /**
     * Pending message or sync loss.
     * @param dispatchAt bit count when it is dispatched
     * @param syncStart bit position of the start of the message sync, or -1 for a sync loss
     * @param pattern of the message sync, placed at the start of the message, or null for a sync loss
     * @param syncLoss bit count of a sync loss
     */
    private record Pending(long dispatchAt, long syncStart, boolean[] pattern, int syncLoss) {}
}
