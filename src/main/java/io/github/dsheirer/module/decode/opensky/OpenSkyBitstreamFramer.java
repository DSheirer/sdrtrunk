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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.sample.Listener;

/**
 * Frames the symbol decisions of a demodulated bitstream recording into slot messages.
 *
 * The recorded symbols are delayed by a sync span, so that a sync is found before its first symbol goes to the slot
 * assembler.
 */
public class OpenSkyBitstreamFramer
{
    private static final int SPAN = OpenSkySlot.SYNC_SPAN;
    /** Mismatched sync symbols for a sync anywhere.  Random symbols have 37 matches in 4^12 positions. */
    private static final int MAX_ERRORS = 1;
    /** Mismatched sync symbols for a sync where the previous slot ends.  Random symbols average 9. */
    private static final int MAX_PREDICTED_ERRORS = 3;
    private final OpenSkySlotAssembler mAssembler;
    private final long mStartTimestamp;
    private final int[] mHistory = new int[2 * SPAN];
    private long mPosition;
    private long mLastStart = -SPAN;

    /**
     * Constructs an instance
     * @param messages listener
     * @param startTimestamp of the recording
     */
    public OpenSkyBitstreamFramer(Listener<IMessage> messages, long startTimestamp)
    {
        mAssembler = new OpenSkySlotAssembler(messages);
        mStartTimestamp = startTimestamp;
    }

    /** Processes the next symbol. */
    public void receive(Dibit dibit)
    {
        //Keep the last sync span of symbols twice, so that the span is always contiguous
        int index = (int)(mPosition % SPAN);
        int level = OpenSkySlot.toLevel(dibit);
        mHistory[index] = level;
        mHistory[index + SPAN] = level;
        mPosition++;

        if(mPosition < SPAN)
        {
            return;
        }

        //The oldest symbol in the history is the first symbol of the span
        long start = mPosition - SPAN;
        int errors = OpenSkySlot.countSyncErrors(mHistory, (int)(mPosition % SPAN));
        boolean predicted = mAssembler.isActive() && mAssembler.getCount() == 0;

        if(start - mLastStart >= SPAN && (errors <= MAX_ERRORS || (predicted && errors <= MAX_PREDICTED_ERRORS)))
        {
            mLastStart = start;
            mAssembler.start(errors, getTimestamp(start));
        }

        mAssembler.receive(mHistory[(int)(mPosition % SPAN)], getTimestamp(start));
    }

    private long getTimestamp(long position)
    {
        return mStartTimestamp + 1000L * position / OpenSkyDemodulator.BAUD;
    }
}
