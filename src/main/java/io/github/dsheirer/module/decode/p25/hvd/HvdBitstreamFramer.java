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
    private final Listener<IMessage> mMessages;
    private final HvdSlotAssembler mAssembler;
    private final long mStartTimestamp;
    private long mRegister;
    private long mPosition;
    private long mLastSync;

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
        long timestamp = mStartTimestamp + 1000L * mPosition / HvdDemodulator.BAUD;

        if(mAssembler.isActive())
        {
            mAssembler.receive(dibit.getValue(), timestamp);
            return;
        }

        if(mPosition < SYNC)
        {
            return;
        }

        long elapsed = mPosition - mLastSync;
        boolean tracking = mLastSync > 0 && elapsed <= (long)HvdFramer.TRACKED_FRAMES * FRAME;
        int errors = Long.bitCount(mRegister ^ SYNC_WORD);

        if(errors <= (tracking && elapsed % FRAME == 0 ? MAX_PREDICTED_ERRORS : MAX_ERRORS))
        {
            //The recorded symbol clock can slip by one symbol between frames
            if(tracking && elapsed > FRAME + 1)
            {
                mMessages.receive(new SyncLossMessage(timestamp, (int)(2 * (elapsed - FRAME)), Protocol.P25_HVD));
            }

            mLastSync = mPosition;
            mAssembler.start(errors);
        }
    }
}
