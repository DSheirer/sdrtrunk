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

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Base station identification or diagnostic.  One word, command 0x3A0, with a 4-bit opcode and 12 bits of data in the
 * address.  The meaning of most values is not known.
 */
public class Diagnostic extends MotorolaTypeIIMessage
{
    private static final int OPCODE_SHIFT = 12;
    private static final int DATA_MASK = 0xFFF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the opcode and data
     */
    public Diagnostic(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.DIAGNOSTIC;
    }

    /**
     * Opcode
     */
    public int getOpcode()
    {
        return getWord(0).getAddress() >> OPCODE_SHIFT;
    }

    /**
     * Data for the opcode
     */
    public int getData()
    {
        return getWord(0).getAddress() & DATA_MASK;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" OPCODE:").append(String.format("%X", getOpcode())).append(" DATA:")
            .append(String.format("%03X", getData())).toString();
    }
}
