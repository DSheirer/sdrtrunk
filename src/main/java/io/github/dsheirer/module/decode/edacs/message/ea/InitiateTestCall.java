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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Initiate test call: the site tests a working channel.
 */
public class InitiateTestCall extends EDACSExtendedAddressingMessage
{
    private static final IntField CONTROL_CHANNEL_LCN = IntField.length5(10);
    private static final IntField WORKING_CHANNEL_LCN = IntField.length5(16);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public InitiateTestCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.INITIATE_TEST_CALL;
    }

    /**
     * Logical channel number (LCN) of the control channel
     */
    public int getControlChannelLcn()
    {
        return getMessage().getInt(CONTROL_CHANNEL_LCN);
    }

    /**
     * Logical channel number (LCN) of the working channel under test
     */
    public int getWorkingChannelLcn()
    {
        return getMessage().getInt(WORKING_CHANNEL_LCN);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" CONTROL CHANNEL LCN:").append(getControlChannelLcn());
        sb.append(" WORKING CHANNEL LCN:").append(getWorkingChannelLcn());
        return sb.toString();
    }
}
