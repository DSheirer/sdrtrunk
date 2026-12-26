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
 * Patch or multiselect cancelled.  Two words: the patch group in the address of the first, with patch or multiselect
 * status bits, then extended function 0x2021.
 */
public class PatchCancel extends MotorolaTypeIIMessage
{
    /**
     * Extended function opcode of this message
     */
    public static final int OPCODE = 0x2021;
    private MotorolaTypeIITalkgroup mPatchGroup;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the patch group
     * @param second word, with the extended function
     */
    public PatchCancel(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.PATCH_CANCEL;
    }

    /**
     * Patch group talkgroup
     */
    public MotorolaTypeIITalkgroup getPatchGroup()
    {
        if(mPatchGroup == null)
        {
            mPatchGroup = new MotorolaTypeIITalkgroup(CallType.getTalkgroup(getWord(0).getAddress()));
        }

        return mPatchGroup;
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
        return getMessageBuilder().append(" GROUP:").append(getPatchGroup()).toString();
    }
}
