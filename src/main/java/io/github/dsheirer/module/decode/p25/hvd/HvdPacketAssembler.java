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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.sample.Listener;

/**
 * Assembles user data messages from the fragments in pairs of blocks.
 *
 * A fragment is 45 octets, that are all 188 bits of the first block before its format field, and the first 172 bits of the
 * second block. It has the radio address, a count of the remaining fragments that is 1 for the last fragment, and:
 *   First fragment: an octet with an unknown purpose, a CRC flag and 7-bit pad octet count, the message number, and data
 *   Other fragments: the message number, and data
 * The second block has a type that identifies the first fragment.
 */
class HvdPacketAssembler
{
    private static final int FIRST_BLOCK_BITS = 188;
    private static final int SECOND_BLOCK_BITS = 172;
    private static final int FRAGMENT_BITS = FIRST_BLOCK_BITS + SECOND_BLOCK_BITS;
    private static final IntField FRAGMENT_TYPE = IntField.length4(SECOND_BLOCK_BITS);
    private static final int TYPE_FIRST = 0;
    private static final int TYPE_CONTINUED = 1;
    private static final IntField RADIO = IntField.length24(0);
    private static final IntField REMAINING = IntField.length8(24);
    private static final int FIRST_CRC_FLAG = 40;
    private static final IntField FIRST_PAD_OCTETS = IntField.range(41, 47);
    private static final IntField FIRST_NUMBER = IntField.length8(48);
    private static final int FIRST_DATA_START = 56;
    private static final IntField CONTINUED_NUMBER = IntField.length8(32);
    private static final int CONTINUED_DATA_START = 40;
    /** An SNDCP header, or the smallest SNDCP message with a CRC */
    private static final int MINIMUM_DATA_BITS = 32;

    private final Listener<IMessage> mMessages;
    private HvdMessage mFirstBlock;
    private BinaryMessage mData;
    private int mPointer;
    private int mRadio;
    private int mNumber;
    private int mRemaining;
    private int mPadBits;
    private boolean mCRC;

    HvdPacketAssembler(Listener<IMessage> messages)
    {
        mMessages = messages;
    }

    /** Processes the next block. A message is discarded when any of its fragments is missing. */
    void receive(HvdMessage message)
    {
        HvdMessage first = mFirstBlock;
        mFirstBlock = null;
        HvdPayload payload = message.getPayload();

        if(payload == null || payload.getType() != HvdPayload.Type.USER_DATA)
        {
            return;
        }

        if(message.getBlock() % 2 == 1)
        {
            mFirstBlock = message;
        }
        else if(first != null && first.getBlock() == message.getBlock() - 1)
        {
            BinaryMessage fragment = new BinaryMessage(FRAGMENT_BITS);
            fragment.load(0, first.getPayload().getMessage().getSubMessage(0, FIRST_BLOCK_BITS));
            fragment.load(FIRST_BLOCK_BITS, payload.getMessage().getSubMessage(0, SECOND_BLOCK_BITS));
            process(fragment, payload.getMessage().getInt(FRAGMENT_TYPE), message);
        }
    }

    private void process(BinaryMessage fragment, int type, HvdMessage message)
    {
        int radio = fragment.getInt(RADIO);
        int remaining = fragment.getInt(REMAINING);

        if(type == TYPE_FIRST && remaining > 0)
        {
            mRadio = radio;
            mRemaining = remaining;
            mCRC = fragment.get(FIRST_CRC_FLAG);
            mPadBits = fragment.getInt(FIRST_PAD_OCTETS) * 8;
            mNumber = fragment.getInt(FIRST_NUMBER);
            mPointer = 0;
            mData = new BinaryMessage(FRAGMENT_BITS - FIRST_DATA_START + (remaining - 1) *
                (FRAGMENT_BITS - CONTINUED_DATA_START));
            append(fragment, FIRST_DATA_START);
        }
        else if(type == TYPE_CONTINUED && mData != null && radio == mRadio && remaining == mRemaining - 1 &&
            fragment.getInt(CONTINUED_NUMBER) == mNumber)
        {
            mRemaining = remaining;
            append(fragment, CONTINUED_DATA_START);
        }
        else
        {
            mData = null;
        }

        if(mData != null && mRemaining == 1)
        {
            int length = mData.size() - mPadBits;

            if(length >= MINIMUM_DATA_BITS)
            {
                mMessages.receive(new HvdPacketMessage(message.getTimestamp(), message.getPayload().getNAC(), mRadio,
                    mNumber, new CorrectedBinaryMessage(mData.getSubMessage(0, length)), mCRC));
            }

            mData = null;
        }
    }

    private void append(BinaryMessage fragment, int start)
    {
        mData.load(mPointer, fragment.getSubMessage(start, FRAGMENT_BITS));
        mPointer += FRAGMENT_BITS - start;
    }
}
