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
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * Private call queued because no voice channel is free.  Two words: the calling radio, then command 0x302 with the
 * called radio.
 */
public class PrivateCallBusyQueued extends UnitMessage
{
    private MotorolaTypeIIRadioIdentifier mTarget;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the calling radio
     * @param second word, with the called radio
     */
    public PrivateCallBusyQueued(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, Role.FROM, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.PRIVATE_CALL_BUSY_QUEUED;
    }

    /**
     * Called radio
     */
    public MotorolaTypeIIRadioIdentifier getTarget()
    {
        if(mTarget == null)
        {
            mTarget = new MotorolaTypeIIRadioIdentifier(getWord(1).getAddress(), Role.TO);
        }

        return mTarget;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTarget());
            mIdentifiers.add(getRadio());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return getUnitBuilder().append(" TO:").append(getTarget()).toString();
    }
}
