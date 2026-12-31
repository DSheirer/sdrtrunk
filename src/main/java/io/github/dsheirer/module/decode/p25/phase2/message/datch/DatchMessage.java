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

package io.github.dsheirer.module.decode.p25.phase2.message.datch;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.phase2.message.P25P2Message;
import java.util.List;

/**
 * Motorola TDMA data channel (DATCH) message: 17 octets and a CRC-16, decoded from one timeslot.  The first octet is the
 * message type.  This base class is used for message types that haven't been identified and for messages that fail the
 * CRC check.
 */
public class DatchMessage extends P25P2Message
{
    /**
     * Message type for a message that carries MAC structures.  This is also a MAC PDU header with a type of SIGNAL.
     */
    public static final int TYPE_MAC_SIGNALING = 0x00;
    /**
     * Message type for the inbound schedule.
     */
    public static final int TYPE_INBOUND_SCHEDULE = 0x04;
    private static final IntField TYPE = IntField.length8(0);

    /**
     * Constructs an instance
     * @param message with 136 information bits and a 16-bit CRC
     * @param timeslot for the message
     * @param timestamp of the message
     */
    public DatchMessage(CorrectedBinaryMessage message, int timeslot, long timestamp)
    {
        super(message, 0, timeslot, timestamp);
    }

    /**
     * Type of the decoded message
     * @param message with the decoded bits
     * @return type value
     */
    public static int getType(CorrectedBinaryMessage message)
    {
        return message.getInt(TYPE);
    }

    /**
     * Message type
     */
    public int getType()
    {
        return getType(getMessage());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("TS").append(getTimeslot()).append(" DATCH-S");

        if(isValid())
        {
            sb.append(" UNKNOWN MESSAGE TYPE:").append(getType());
        }
        else
        {
            sb.append(" [CRC ERROR]");
        }

        sb.append(" MSG:").append(getMessage().toHexString());
        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }
}
