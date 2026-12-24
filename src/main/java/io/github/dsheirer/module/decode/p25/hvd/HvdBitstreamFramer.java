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

package io.github.dsheirer.module.decode.p25.hvd;

import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.FRAME;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.SYNC;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.SYNC_WORD;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;

/** Frames the symbol decisions of a demodulated bitstream recording into slot messages. */
public class HvdBitstreamFramer
{
    private static final long SYNC_MASK = 0xFFFFFFFFFFFFL;
    private static final int MAX_ERRORS = 4;
    /** At the predicted frame boundary only. Random bits average 24 errors, and 14 or fewer 0.3% of the time. */
    private static final int MAX_PREDICTED_ERRORS = 14;
    /**
     * Symbols by which the recorded symbol clock can slip between frames. The sync word shifted by one symbol has 11
     * errors, so a weak match at the predicted boundary can be a strong sync that is one symbol late.
     */
    private static final int MAX_SLIP = 1;
    private final Listener<IMessage> mMessages;
    private final HvdSlotAssembler mAssembler;
    private final long mStartTimestamp;
    private long mRegister;
    private long mPosition;
    private long mLastSync;
    private final int[] mPendingDibits = new int[MAX_SLIP];
    private int mPendingCount;
    private int mPendingErrors;
    private boolean mPending;

    /**
     * Constructs an instance
     * @param messages listener
     * @param startTimestamp of the recording
     */
    public HvdBitstreamFramer(Listener<IMessage> messages, long startTimestamp)
    {
        mMessages = messages;
        mAssembler = new HvdSlotAssembler(messages);
        mStartTimestamp = startTimestamp;
    }

    /** Processes the next symbol. */
    public void receive(Dibit dibit)
    {
        mPosition++;
        mRegister = (mRegister << 2 | dibit.getValue()) & SYNC_MASK;

        if(mAssembler.isActive())
        {
            mAssembler.receive(dibit.getValue(), getTimestamp(mPosition));
            return;
        }

        if(mPosition < SYNC)
        {
            return;
        }

        int errors = Long.bitCount(mRegister ^ SYNC_WORD);

        if(errors <= MAX_ERRORS)
        {
            mPending = false;
            synchronize(errors, mPosition);
            return;
        }

        if(mPending)
        {
            mPendingDibits[mPendingCount++] = dibit.getValue();

            if(mPendingCount == MAX_SLIP)
            {
                //There isn't a strong sync after the weak sync, so start the frame at the weak sync
                mPending = false;
                synchronize(mPendingErrors, mPosition - mPendingCount);

                for(int x = 0; x < mPendingCount; x++)
                {
                    mAssembler.receive(mPendingDibits[x], getTimestamp(mPosition - mPendingCount + x + 1));
                }
            }
            return;
        }

        long elapsed = mPosition - mLastSync;

        if(isTracking(elapsed) && elapsed % FRAME == 0 && errors <= MAX_PREDICTED_ERRORS)
        {
            mPending = true;
            mPendingCount = 0;
            mPendingErrors = errors;
        }
    }

    /**
     * Starts a frame
     * @param errors in the sync
     * @param position of the last sync symbol
     */
    private void synchronize(int errors, long position)
    {
        long elapsed = position - mLastSync;

        if(isTracking(elapsed) && elapsed > FRAME + MAX_SLIP)
        {
            mMessages.receive(new SyncLossMessage(getTimestamp(position), (int)(2 * (elapsed - FRAME)),
                Protocol.P25_HVD));
        }

        mLastSync = position;
        mAssembler.start(errors);
    }

    private boolean isTracking(long elapsed)
    {
        return mLastSync > 0 && elapsed <= (long)HvdFramer.TRACKED_FRAMES * FRAME;
    }

    private long getTimestamp(long position)
    {
        return mStartTimestamp + 1000L * position / HvdDemodulator.BAUD;
    }
}
