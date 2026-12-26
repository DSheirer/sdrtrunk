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
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.moto.type.CallType;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Group call update: a group call that is in progress on a voice channel.  One word, with the talkgroup in the address
 * and the channel number in the command.
 */
public class GroupUpdate extends MotorolaTypeIIMessage
{
    private MotorolaTypeIITalkgroup mTalkgroup;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the talkgroup and channel
     */
    public GroupUpdate(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.GROUP_UPDATE;
    }

    /**
     * Voice channel number
     */
    public int getChannelNumber()
    {
        return getWord(0).getCommand();
    }

    /**
     * Talkgroup, without the status bits
     */
    public MotorolaTypeIITalkgroup getTalkgroup()
    {
        if(mTalkgroup == null)
        {
            mTalkgroup = new MotorolaTypeIITalkgroup(CallType.getTalkgroup(getWord(0).getAddress()));
        }

        return mTalkgroup;
    }

    /**
     * Indicates if the call is flagged as encrypted
     */
    public boolean isEncrypted()
    {
        return CallType.isEncrypted(getWord(0).getAddress());
    }

    /**
     * Describes the call type and encryption, or an empty string for a normal clear call.
     */
    public String getCallOptions()
    {
        return CallType.getCallOptions(getWord(0).getAddress());
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getTalkgroup());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" TO:").append(getTalkgroup());
        sb.append(" CHAN:").append(getChannelNumber());
        appendCallOptions(sb, getCallOptions());
        return sb.toString();
    }
}
