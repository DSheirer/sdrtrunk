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
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import java.util.ArrayList;
import java.util.List;

/**
 * Base group call that the decoder does not follow: a TDMA or data call.
 */
public abstract class GroupCall extends EDACSExtendedAddressingMessage
{
    private EDACSTalkgroup mGroup;
    private EDACSRadio mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected GroupCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    /**
     * Logical channel number (LCN) of the working channel.  Values above 25 are call status values.
     */
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    /**
     * Called talkgroup
     */
    public EDACSTalkgroup getGroup()
    {
        if(mGroup == null)
        {
            mGroup = new EDACSTalkgroup(getMessage().getInt(GROUP));
        }

        return mGroup;
    }

    /**
     * Calling radio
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
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getGroup());

            if(getSource().getValue() > 0)
            {
                mIdentifiers.add(getSource());
            }
        }

        return mIdentifiers;
    }

    /**
     * Creates a string builder with the message type and the fields of the call.
     */
    protected StringBuilder getCallBuilder()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getGroup());
        appendLcn(sb, getLcn());
        return sb;
    }
}
