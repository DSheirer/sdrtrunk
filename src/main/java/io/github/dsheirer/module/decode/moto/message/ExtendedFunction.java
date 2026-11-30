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

import io.github.dsheirer.module.decode.moto.type.ExtendedFunctionType;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Extended function for a radio that has no message class of its own: a denial of a request, or a command to the
 * radio or its acknowledgement.  Two words: the radio, then command 0x30B with the extended function opcode in the
 * address.
 */
public class ExtendedFunction extends UnitMessage
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the extended function
     */
    public ExtendedFunction(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, ExtendedFunctionType.fromOpcode(second.getAddress()).getRole(), first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.EXTENDED_FUNCTION;
    }

    /**
     * Extended function opcode
     */
    public int getOpcode()
    {
        return getWord(1).getAddress();
    }

    /**
     * Extended function type, or UNKNOWN
     */
    public ExtendedFunctionType getExtendedFunctionType()
    {
        return ExtendedFunctionType.fromOpcode(getOpcode());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getUnitBuilder();
        ExtendedFunctionType type = getExtendedFunctionType();

        if(type != ExtendedFunctionType.UNKNOWN)
        {
            sb.append(" ").append(type);
        }

        sb.append(" OPCODE:").append(String.format("%04X", getOpcode()));
        return sb.toString();
    }
}
