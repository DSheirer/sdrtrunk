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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIIRadioIdentifier;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.moto.type.CallType;
import java.util.ArrayList;
import java.util.List;

/**
 * Base group voice channel grant.  The first word has the calling radio in the address.  The second word has the
 * talkgroup, with its status bits, in the address.
 */
public abstract class GroupGrant extends ChannelGrant
{
    private MotorolaTypeIITalkgroup mTalkgroup;
    private MotorolaTypeIIRadioIdentifier mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the grant command and calling radio
     * @param second word, with the talkgroup and channel number
     */
    protected GroupGrant(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    /**
     * Talkgroup, without the status bits
     */
    public MotorolaTypeIITalkgroup getTalkgroup()
    {
        if(mTalkgroup == null)
        {
            mTalkgroup = new MotorolaTypeIITalkgroup(CallType.getTalkgroup(getWord(1).getAddress()));
        }

        return mTalkgroup;
    }

    /**
     * Calling radio
     */
    public MotorolaTypeIIRadioIdentifier getSource()
    {
        if(mSource == null)
        {
            mSource = new MotorolaTypeIIRadioIdentifier(getWord(0).getAddress(), Role.FROM);
        }

        return mSource;
    }

    @Override
    public boolean isEncrypted()
    {
        return CallType.isEncrypted(getWord(1).getAddress());
    }

    @Override
    public String getCallOptions()
    {
        return CallType.getCallOptions(getWord(1).getAddress());
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTalkgroup());
            mIdentifiers.add(getSource());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getTalkgroup());
        sb.append(" CHAN:").append(getChannelNumber());
        appendCallOptions(sb, getCallOptions());
        return sb.toString();
    }
}
