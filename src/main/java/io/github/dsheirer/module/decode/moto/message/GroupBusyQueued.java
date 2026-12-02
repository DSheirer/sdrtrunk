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
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * Group call queued because no voice channel is free.  The word with command 0x300 has the talkgroup in the address.
 * It is sent alone, or after a word with command 0x308 and the calling radio in the address.
 */
public class GroupBusyQueued extends MotorolaTypeIIMessage
{
    private MotorolaTypeIITalkgroup mTalkgroup;
    private MotorolaTypeIIRadioIdentifier mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param words of the message: one or two
     */
    public GroupBusyQueued(long timestamp, OutboundSignallingWord... words)
    {
        super(timestamp, words);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.GROUP_BUSY_QUEUED;
    }

    /**
     * Indicates if this message identifies the calling radio.
     */
    public boolean hasSource()
    {
        return getWordCount() > 1;
    }

    /**
     * Calling radio, or null.
     */
    public MotorolaTypeIIRadioIdentifier getSource()
    {
        if(mSource == null && hasSource())
        {
            mSource = new MotorolaTypeIIRadioIdentifier(getWord(0).getAddress(), Role.FROM);
        }

        return mSource;
    }

    /**
     * Talkgroup, without the status bits
     */
    public MotorolaTypeIITalkgroup getTalkgroup()
    {
        if(mTalkgroup == null)
        {
            mTalkgroup = new MotorolaTypeIITalkgroup(CallType.getTalkgroup(getWord(getWordCount() - 1).getAddress()));
        }

        return mTalkgroup;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTalkgroup());

            if(hasSource())
            {
                mIdentifiers.add(getSource());
            }
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(hasSource())
        {
            sb.append(" FM:").append(getSource());
        }

        sb.append(" TO:").append(getTalkgroup());
        return sb.toString();
    }
}
