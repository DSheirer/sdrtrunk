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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;

/**
 * Rejection of a received message that the station can't accept: rej followed by the message identifier
 */
public class MessageReject extends AddressedMessage
{
    private static final int IDENTIFIER_START = TEXT_START + 3;

    /**
     * Constructs an instance
     */
    public MessageReject(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.REJECT;
    }

    /**
     * Identifier of the message that this message refers to.  A closing brace precedes the reply acknowledgement.
     */
    public String getReferencedMessageId()
    {
        return getInformation().getText(IDENTIFIER_START).split("}", -1)[0].trim();
    }

    @Override
    public String getDetails()
    {
        return "TO:" + getAddressee() + " REJECTS:" + getReferencedMessageId();
    }
}
