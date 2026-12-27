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
import io.github.dsheirer.bits.IntField;

/**
 * Base class for the messages that are addressed to a station, a group or all stations: a nine character addressee
 * between colons, followed by the text and an optional message identifier.
 *
 * The text ends with {ID when the sender requests an acknowledgement, or {ID}RR where RR is a reply that acknowledges
 * the identifier of a message in the opposite direction.
 */
public abstract class AddressedMessage extends APRSMessage
{
    static final int ADDRESSEE_LENGTH = 9;
    static final IntField ADDRESSEE_END = IntField.length8(80);
    static final int TEXT_START = 11;
    private static final int MAXIMUM_IDENTIFIER_LENGTH = 5;
    private final int mIdentifierStart;

    /**
     * Constructs an instance
     */
    protected AddressedMessage(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);

        //Use the last opening brace, since the text can also have one
        int start = -1;
        int next = getInformation().indexOf('{', TEXT_START);

        while(next >= 0)
        {
            start = next;
            next = getInformation().indexOf('{', next + 1);
        }

        mIdentifierStart = isIdentifier(start) ? start : -1;
    }

    private boolean isIdentifier(int start)
    {
        if(start < 0)
        {
            return false;
        }

        String[] parts = getInformation().getText(start + 1).split("}", -1);
        return parts.length <= 2 && !parts[0].isEmpty() && parts[0].length() <= MAXIMUM_IDENTIFIER_LENGTH &&
            !parts[0].contains(" ");
    }

    /**
     * Station or group that the message is addressed to
     */
    public String getAddressee()
    {
        return getInformation().getText(CONTENT_START, CONTENT_START + ADDRESSEE_LENGTH);
    }

    @Override
    protected String getAddressedTo()
    {
        return getAddressee();
    }

    /**
     * Message text without the message identifier
     */
    public String getText()
    {
        return mIdentifierStart >= 0 ? getInformation().getText(TEXT_START, mIdentifierStart) :
            getInformation().getText(TEXT_START);
    }

    /**
     * Indicates if the message has an identifier, which requests an acknowledgement
     */
    public boolean hasMessageId()
    {
        return mIdentifierStart >= 0;
    }

    /**
     * Message identifier or null
     */
    public String getMessageId()
    {
        return hasMessageId() ? getInformation().getText(mIdentifierStart + 1).split("}", -1)[0] : null;
    }

    /**
     * Identifier of the message that this message also acknowledges, or null
     */
    public String getReplyAcknowledge()
    {
        if(hasMessageId())
        {
            String[] parts = getInformation().getText(mIdentifierStart + 1).split("}", -1);
            return parts.length == 2 && !parts[1].isBlank() ? parts[1].trim() : null;
        }

        return null;
    }

    @Override
    public String getDetails()
    {
        return "TO:" + getAddressee() + " " + getText() + (hasMessageId() ? " ID:" + getMessageId() : "") +
            (getReplyAcknowledge() != null ? " ACKNOWLEDGES:" + getReplyAcknowledge() : "");
    }
}
