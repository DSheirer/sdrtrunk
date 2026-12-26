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
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.moto.type.CallType;
import java.util.ArrayList;
import java.util.List;

/**
 * Base message from a radio about a talkgroup.  Two words: the first has the radio in the address and the second has
 * the talkgroup in the address.  The low four bits of the second address are not part of the talkgroup.
 */
public abstract class UnitTalkgroupMessage extends UnitMessage
{
    private MotorolaTypeIITalkgroup mTalkgroup;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the talkgroup
     */
    protected UnitTalkgroupMessage(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, Role.FROM, first, second);
    }

    /**
     * Talkgroup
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
     * Low four bits of the second address, which carry a value in some messages.
     */
    protected int getValue()
    {
        return getWord(1).getAddress() & CallType.STATUS_MASK;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTalkgroup());
            mIdentifiers.add(getRadio());
        }

        return mIdentifiers;
    }

    /**
     * Creates a string builder with the message type, the radio and the talkgroup.
     */
    protected StringBuilder getUnitTalkgroupBuilder()
    {
        return getUnitBuilder().append(" TO:").append(getTalkgroup());
    }

    @Override
    public String toString()
    {
        return getUnitTalkgroupBuilder().toString();
    }
}
