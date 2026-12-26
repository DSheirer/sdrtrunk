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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.message.IDataChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Data group call.  The decoder reports it as an event and does not follow it.
 */
public class DataGroupCall extends GroupCall implements IDataChannelGrant
{
    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public DataGroupCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DATA_GROUP_CALL;
    }

    /**
     * Talkgroup 0 is not a group call.
     */
    @Override
    public boolean hasDataChannel()
    {
        return isChannel(getLcn()) && getGroup().getValue() != 0;
    }

    @Override
    public String getDataCallDetails()
    {
        return "GROUP";
    }

    @Override
    public String toString()
    {
        return getCallBuilder().toString();
    }
}
