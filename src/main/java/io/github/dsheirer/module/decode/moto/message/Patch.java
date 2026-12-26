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
 * Patch or multiselect: a talkgroup that is a member of a patch group.  Two words: the member talkgroup in the
 * address of the first, with patch or multiselect status bits, then command 0x340 with the patch group in the low 12
 * bits of the address.  A patch group is listed as a member of itself.
 */
public class Patch extends MotorolaTypeIIMessage
{
    private static final int PATCH_GROUP_MASK = 0xFFF;
    private static final int PATCH_GROUP_SHIFT = 4;
    private MotorolaTypeIITalkgroup mPatchGroup;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the member talkgroup
     * @param second word, with the patch group
     */
    public Patch(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.PATCH;
    }

    /**
     * Patch group talkgroup
     */
    public MotorolaTypeIITalkgroup getPatchGroup()
    {
        if(mPatchGroup == null)
        {
            mPatchGroup = new MotorolaTypeIITalkgroup((getWord(1).getAddress() & PATCH_GROUP_MASK) << PATCH_GROUP_SHIFT);
        }

        return mPatchGroup;
    }

    /**
     * Value of the talkgroup that is a member of the patch group
     */
    public int getMemberTalkgroup()
    {
        return CallType.getTalkgroup(getWord(0).getAddress());
    }

    /**
     * Call type of the patch group: a patch or a multiselect
     */
    public CallType getCallType()
    {
        return CallType.fromAddress(getWord(0).getAddress());
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getPatchGroup());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return new StringBuilder(getCallType().toString()).append(" GROUP:").append(getPatchGroup())
            .append(" MEMBER:").append(getMemberTalkgroup()).toString();
    }
}
