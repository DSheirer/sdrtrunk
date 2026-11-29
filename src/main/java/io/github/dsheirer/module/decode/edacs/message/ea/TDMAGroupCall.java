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
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * TDMA group call.  The decoder does not follow TDMA calls.
 */
public class TDMAGroupCall extends EDACSExtendedAddressingMessage
{
    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public TDMAGroupCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.TDMA_GROUP_CALL;
    }

    /**
     * Logical channel number (LCN) of the working channel.  Values above 25 are call status values.
     */
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    /**
     * Called talkgroup value
     */
    public int getGroup()
    {
        return getMessage().getInt(GROUP);
    }

    /**
     * Calling radio value
     */
    public int getSource()
    {
        return getMessage().getInt(SOURCE);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getGroup());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
