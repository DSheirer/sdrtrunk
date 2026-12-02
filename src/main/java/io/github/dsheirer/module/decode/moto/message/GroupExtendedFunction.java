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
 * Extended function for a talkgroup that has no message class of its own.  Two words: the talkgroup, then command
 * 0x30B with the group flag and the extended function opcode in the address.  The meaning of the opcodes is not
 * known.
 */
public class GroupExtendedFunction extends MotorolaTypeIIMessage
{
    private MotorolaTypeIITalkgroup mTalkgroup;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the talkgroup
     * @param second word, with the extended function
     */
    public GroupExtendedFunction(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.GROUP_EXTENDED_FUNCTION;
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
     * Extended function opcode
     */
    public int getOpcode()
    {
        return getWord(1).getAddress();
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
        return getMessageBuilder().append(" TO:").append(getTalkgroup()).append(" OPCODE:")
            .append(String.format("%04X", getOpcode())).toString();
    }
}
