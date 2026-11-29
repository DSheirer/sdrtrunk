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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Channel assignment to a radio for a service that is not known.  The decoder does not follow it.
 */
public class ChannelAssignment extends EDACSExtendedAddressingMessage
{
    private EDACSRadio mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public ChannelAssignment(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.CHANNEL_ASSIGNMENT;
    }

    /**
     * Logical channel number (LCN) of the working channel.  Values above 25 are call status values.
     */
    public int getLcn()
    {
        return getMessage().getInt(WORD_2_LCN);
    }

    /**
     * Radio that the channel is assigned to
     */
    public EDACSRadio getSource()
    {
        if(mSource == null)
        {
            mSource = new EDACSRadio(getMessage().getInt(SOURCE), Role.FROM);
        }

        return mSource;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getSource());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FM:").append(getSource());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
