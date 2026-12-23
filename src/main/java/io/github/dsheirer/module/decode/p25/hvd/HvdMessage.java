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

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;

/**
 * One raw 276-bit slot in transmission order. No error correction or CRC is known.
 *
 * The timeslot is the slot's place in the frame, 1 to 4, so that the message views can show and filter each slot. The
 * channel itself is a single timeslot channel until more is known about the payload.
 */
public class HvdMessage extends Message
{
    private final int mTimeslot;
    private final String mHex;
    private final int mSyncErrors;

    HvdMessage(long timestamp, int timeslot, String hex, int syncErrors)
    {
        super(timestamp);
        mTimeslot = timeslot;
        mHex = hex;
        mSyncErrors = syncErrors;
    }

    @Override
    public int getTimeslot()
    {
        return mTimeslot;
    }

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
        return "P25 HVD TS" + mTimeslot + " " + mHex + (mSyncErrors > 0 ? " SYNC BIT ERRORS:" + mSyncErrors : "");
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.P25_HVD;
    }

    @Override
    public boolean isValid()
    {
        //Validity here means a complete slot following detected frame sync.
        return true;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }
}
