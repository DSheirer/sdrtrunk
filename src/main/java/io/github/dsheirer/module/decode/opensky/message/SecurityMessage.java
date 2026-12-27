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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Segment of the message that the network sends when a unit's data link starts.  CDPD exchanges encryption keys at this
 * point, so this is probably the key exchange.  On DART the content is zeros, which suggests that the data isn't encrypted.
 */
public class SecurityMessage extends OpenSkyLinkMessage
{
    static final int PROTOCOL_ID = 1;
    private static final int MORE_SEGMENTS = 0;
    private static final IntField PROTOCOL = IntField.length4(4);
    //After the protocol octet, and the three octets that start the first segment
    private static final int FIRST_CONTENT = 32;
    private static final int LAST_CONTENT = 8;

    SecurityMessage(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        //Bit 1 is set in both segments, and clear in registration messages
        return getOctets(message) > 1 && message.get(1) && message.getInt(PROTOCOL) == PROTOCOL_ID;
    }

    /**
     * Indicates that another segment follows
     */
    public boolean hasMoreSegments()
    {
        return getMessage().get(MORE_SEGMENTS);
    }

    /**
     * Indicates that the content is zeros
     */
    public boolean isEmpty()
    {
        return getMessage().nextSetBit(hasMoreSegments() ? FIRST_CONTENT : LAST_CONTENT) < 0;
    }

    @Override
    public String toString()
    {
        return "SECURITY " + (hasMoreSegments() ? "FIRST" : "LAST") + " SEGMENT" +
            (isEmpty() ? " NO KEYS" : " HAS CONTENT");
    }
}
