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

import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBandReceiver;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;

/**
 * One 276-bit block in transmission order, with the error corrected payload when it can be decoded.
 *
 * It isn't known if the four blocks of a frame are TDMA timeslots, so every message is for timeslot 0 of a single timeslot
 * channel, and has the block's place in the frame, 1 to 4, for the message views to show and filter.
 */
public class HvdMessage extends Message implements IFrequencyBandReceiver
{
    private final int mBlock;
    private final String mHex;
    private final int mSyncErrors;
    private final HvdPayload mPayload;

    HvdMessage(long timestamp, int block, String hex, int syncErrors)
    {
        super(timestamp);
        mBlock = block;
        mHex = hex;
        mSyncErrors = syncErrors;
        mPayload = HvdPayload.decode(hex, block);
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    /** Place of the block in the frame, 1 to 4 */
    public int getBlock()
    {
        return mBlock;
    }

    /** The error corrected payload, or null if the slot has too many errors. */
    public HvdPayload getPayload()
    {
        return mPayload;
    }

    /** The slot as received, without error correction */
    public String getHex()
    {
        return mHex;
    }

    /** Bit errors in the 48-bit sync of this slot's frame, as a measure of signal quality. */
    public int getSyncErrors()
    {
        return mSyncErrors;
    }

    @Override
    public String toString()
    {
        return "P25 HVD BLOCK " + mBlock + " " + (mPayload != null ? mPayload : "**FEC FAILED** " + mHex) + (mSyncErrors > 0 ? " SYNC BIT ERRORS:" + mSyncErrors : "");
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.P25_HVD;
    }

    @Override
    public boolean isValid()
    {
        return mPayload != null;
    }

    @Override
    public List<IBandChannelDescriptor> getChannels()
    {
        return mPayload != null ? mPayload.getChannels() : List.of();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mPayload != null ? mPayload.getIdentifiers() : List.of();
    }
}
