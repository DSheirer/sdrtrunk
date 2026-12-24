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

package io.github.dsheirer.module.decode.edacs.message.standard;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Assigns a talkgroup to an auxiliary control channel (TSB 69.3 6.2.4.15).
 */
public class StandardAuxiliaryControlChannel extends EDACSStandardMessage
{
    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardAuxiliaryControlChannel(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.AUXILIARY_CONTROL_CHANNEL;
    }

    /**
     * Logical channel number (LCN) of the auxiliary control channel
     */
    public int getControlChannelLcn()
    {
        return getMessage().getInt(LCN_D);
    }

    /**
     * Talkgroup
     */
    public EDACSStandardTalkgroup getGroup()
    {
        return talkgroup(GROUP);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getGroup());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" TO:");
        appendGroup(sb, getGroup());
        appendLcn(sb, getControlChannelLcn());
        return sb.toString();
    }
}
