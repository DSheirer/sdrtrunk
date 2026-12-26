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

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * OmniLink trespass permitted: a radio of another system is allowed on this one.  Two words: the radio, then command
 * 0x31B with the system ID of the radio.
 */
public class OmniLinkTrespass extends UnitMessage
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the system ID
     */
    public OmniLinkTrespass(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, Role.FROM, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.OMNILINK_TRESPASS;
    }

    /**
     * System ID of the radio
     */
    public int getSystem()
    {
        return getWord(1).getAddress();
    }

    @Override
    public String toString()
    {
        return getUnitBuilder().append(" SYSTEM:").append(formatSystem(getSystem())).toString();
    }
}
