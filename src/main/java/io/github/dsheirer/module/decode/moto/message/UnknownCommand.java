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
 * Outbound signalling word with a command that the decoder doesn't recognize: not a channel number and not one of the
 * known commands.  It's reported so that unknown commands can be counted, e.g. by the survey's opcode inventory.
 */
public class UnknownCommand extends MotorolaTypeIIMessage
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the unknown command
     */
    public UnknownCommand(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.UNKNOWN;
    }

    /**
     * Command of the word
     */
    public int getCommand()
    {
        return getWord(0).getCommand();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(String.format(" COMMAND:%03X ADDRESS:%04X %s", getCommand(), getWord(0).getAddress(),
            getWord(0).isGroup() ? "GROUP" : "INDIVIDUAL"));
        return sb.toString();
    }
}
