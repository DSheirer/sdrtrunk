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

/**
 * Base voice channel grant.  Two words: the first has command 0x308 for analog voice or 0x321 for digital voice, and
 * the second has the channel number in the command.
 */
public abstract class ChannelGrant extends MotorolaTypeIIMessage
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the grant command
     * @param second word, with the channel number
     */
    protected ChannelGrant(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    /**
     * Voice channel number
     */
    public int getChannelNumber()
    {
        return getWord(1).getCommand();
    }

    /**
     * Indicates if the channel is granted for digital voice.
     */
    public abstract boolean isDigital();

    /**
     * Indicates if the call is flagged as encrypted.  Only a group call has the flag.
     */
    public boolean isEncrypted()
    {
        return false;
    }

    /**
     * Describes the call type and encryption of a group call, or an empty string.
     */
    public String getCallOptions()
    {
        return "";
    }
}
