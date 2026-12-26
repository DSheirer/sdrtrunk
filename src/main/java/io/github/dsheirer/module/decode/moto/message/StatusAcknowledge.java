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
 * Acknowledgement of a status that a radio sent.  Two words: the radio, then extended functions 0x26E0 to 0x26E7 with
 * the status in the low three bits.
 */
public class StatusAcknowledge extends UnitMessage
{
    /**
     * Lowest and highest extended function opcodes of this message
     */
    public static final int OPCODE_MINIMUM = 0x26E0;
    public static final int OPCODE_MAXIMUM = 0x26E7;
    private static final int STATUS_MASK = 0x7;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the extended function
     */
    public StatusAcknowledge(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, Role.FROM, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.STATUS_ACKNOWLEDGE;
    }

    /**
     * Status number, 1 to 8
     */
    public int getStatus()
    {
        return (getWord(1).getAddress() & STATUS_MASK) + 1;
    }

    @Override
    public String toString()
    {
        return getUnitBuilder().append(" STATUS:").append(getStatus()).toString();
    }
}
