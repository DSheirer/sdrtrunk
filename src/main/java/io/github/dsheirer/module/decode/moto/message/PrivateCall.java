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
import java.util.ArrayList;
import java.util.List;

/**
 * Base private call voice channel grant, which is repeated for the duration of the call.  The first word has the
 * called radio in the address and the second word has the calling radio in the address.
 */
public abstract class PrivateCall extends ChannelGrant
{
    private MotorolaTypeIIRadioIdentifier mTarget;
    private MotorolaTypeIIRadioIdentifier mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the grant command and called radio
     * @param second word, with the calling radio and channel number
     */
    protected PrivateCall(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    /**
     * Called radio
     */
    public MotorolaTypeIIRadioIdentifier getTarget()
    {
        if(mTarget == null)
        {
            mTarget = new MotorolaTypeIIRadioIdentifier(getWord(0).getAddress(), Role.TO);
        }

        return mTarget;
    }

    /**
     * Calling radio
     */
    public MotorolaTypeIIRadioIdentifier getSource()
    {
        if(mSource == null)
        {
            mSource = new MotorolaTypeIIRadioIdentifier(getWord(1).getAddress(), Role.FROM);
        }

        return mSource;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTarget());
            mIdentifiers.add(getSource());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getTarget());
        sb.append(" CHAN:").append(getChannelNumber());
        return sb.toString();
    }
}
