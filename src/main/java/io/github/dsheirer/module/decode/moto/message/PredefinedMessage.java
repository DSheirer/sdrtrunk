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
 * Predefined message that a radio sent to a talkgroup.  Two words: the radio, then command 0x311 with the talkgroup
 * and the message number.
 */
public class PredefinedMessage extends UnitTalkgroupMessage
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the talkgroup and message number
     */
    public PredefinedMessage(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.PREDEFINED_MESSAGE;
    }

    /**
     * Message number, 1 to 16
     */
    public int getMessageNumber()
    {
        return getValue() + 1;
    }

    @Override
    public String toString()
    {
        return getUnitTalkgroupBuilder().append(" MESSAGE:").append(getMessageNumber()).toString();
    }
}
