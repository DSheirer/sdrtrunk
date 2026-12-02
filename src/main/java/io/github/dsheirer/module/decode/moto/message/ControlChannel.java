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
 * System ID and control channel.  The first word has command 0x308 and the system ID in the address.  The control
 * channel number follows in one of three forms:
 *
 * - a second word with the channel number in the command and 0x1Fxx in the address
 * - a second word with command 0x30B and the channel number in the low 10 bits of a 0x28xx address
 * - both of those, as a second and a third word
 */
public class ControlChannel extends MotorolaTypeIIMessage
{
    private static final int EXTENDED_FUNCTION_COMMAND = 0x30B;
    private static final int CHANNEL_MASK = 0x3FF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param words of the message: two or three
     */
    public ControlChannel(long timestamp, OutboundSignallingWord... words)
    {
        super(timestamp, words);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.CONTROL_CHANNEL;
    }

    /**
     * System ID
     */
    public int getSystem()
    {
        return getWord(0).getAddress();
    }

    /**
     * Control channel number
     */
    public int getChannelNumber()
    {
        OutboundSignallingWord second = getWord(1);

        if(second.getCommand() == EXTENDED_FUNCTION_COMMAND)
        {
            return second.getAddress() & CHANNEL_MASK;
        }

        return second.getCommand();
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" SYSTEM:").append(formatSystem(getSystem())).append(" CHAN:")
            .append(getChannelNumber()).toString();
    }
}
