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
import java.util.Collections;
import java.util.List;

/**
 * Telephone interconnect call voice channel grant, which is repeated for the duration of the call.  The first word
 * has a zero address and the second word has the radio in the address.
 */
public class InterconnectCall extends ChannelGrant
{
    private MotorolaTypeIIRadioIdentifier mRadio;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the grant command
     * @param second word, with the radio and channel number
     */
    public InterconnectCall(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.INTERCONNECT_CALL;
    }

    @Override
    public boolean isDigital()
    {
        return false;
    }

    /**
     * Radio on the call
     */
    public MotorolaTypeIIRadioIdentifier getRadio()
    {
        if(mRadio == null)
        {
            mRadio = new MotorolaTypeIIRadioIdentifier(getWord(1).getAddress(), Role.FROM);
        }

        return mRadio;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getRadio());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" FM:").append(getRadio()).append(" CHAN:").append(getChannelNumber())
            .toString();
    }
}
