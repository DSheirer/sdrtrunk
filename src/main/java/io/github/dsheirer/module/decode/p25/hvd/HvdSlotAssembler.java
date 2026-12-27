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

import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.BLOCK;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.SLOTS;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.sample.Listener;

/**
 * Assembles the dibits that follow a frame sync into one message for each of the four payload slots, with a user data
 * message after the slot that completes it.
 */
class HvdSlotAssembler
{
    private static final String HEX = "0123456789ABCDEF";
    private final Listener<IMessage> mMessages;
    private final HvdPacketAssembler mPacketAssembler;
    private final StringBuilder mHex = new StringBuilder(BLOCK / 2);
    private int mSlot;
    private int mDibits;
    private int mNibble;
    private int mSyncErrors;

    HvdSlotAssembler(Listener<IMessage> messages)
    {
        mMessages = messages;
        mPacketAssembler = new HvdPacketAssembler(messages);
    }

    /**
     * Starts a frame
     * @param syncErrors bit errors in the frame's sync
     */
    void start(int syncErrors)
    {
        mSyncErrors = syncErrors;
        mSlot = 1;
        mDibits = 0;
        mNibble = 0;
        mHex.setLength(0);
    }

    /** Indicates if the current frame needs more dibits. */
    boolean isActive()
    {
        return mSlot != 0;
    }

    /**
     * Adds a payload dibit
     * @param dibit value, 0 to 3
     * @param timestamp of the dibit
     */
    void receive(int dibit, long timestamp)
    {
        mNibble = (mNibble << 2) | dibit;

        if(++mDibits % 2 == 0)
        {
            mHex.append(HEX.charAt(mNibble));
            mNibble = 0;
        }

        if(mDibits == BLOCK)
        {
            HvdMessage message = new HvdMessage(timestamp, mSlot, mHex.toString(), mSyncErrors);
            mHex.setLength(0);
            mDibits = 0;
            mSlot = mSlot == SLOTS ? 0 : mSlot + 1;
            mMessages.receive(message);
            mPacketAssembler.receive(message);
        }
    }
}
