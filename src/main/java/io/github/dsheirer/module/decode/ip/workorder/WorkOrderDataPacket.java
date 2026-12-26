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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.regex.Pattern;

/**
 * Base class for the packets that carry a message, or a fragment of a longer message.
 */
public abstract class WorkOrderDataPacket extends WorkOrderPacket
{
    static final int CONTENT = 21;
    private static final int ACKNOWLEDGED_SEQUENCE = 5;
    private static final int SEQUENCE = 7;
    private static final int CONTENT_LENGTH = 14;
    private static final int MESSAGE_START = 0x8100;
    private static final int MESSAGE_LENGTH = CONTENT + 2;
    private static final int MESSAGE_MARKER = CONTENT + 4;
    private static final int MESSAGE_MARKER_VALUE = 0x4C048214;
    private static final int MESSAGE_HEADER_OCTETS = 8;
    private static final char FIELD_SEPARATOR = '\u00A5';
    private static final Pattern DETAILS_TIME = Pattern.compile("\\d{14}");
    static final int DETAILS_FIELDS = 5;
    static final int DETAILS_TIME_FIELD = 3;

    protected WorkOrderDataPacket(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(header, message, offset);
    }

    /** Identifies the type of message from its content, since there isn't a known type field. */
    static WorkOrderPacketType getType(WorkOrderData data)
    {
        if(!isStart(data))
        {
            return WorkOrderPacketType.DETAILS_CONTINUED;
        }

        String[] fields = getFields(getText(data));
        return fields.length == DETAILS_FIELDS && DETAILS_TIME.matcher(fields[DETAILS_TIME_FIELD]).matches() ?
            WorkOrderPacketType.DETAILS : WorkOrderPacketType.STATUS;
    }

    /** Indicates if this is the first or only fragment of a message */
    private static boolean isStart(WorkOrderData data)
    {
        return data.getInt(CONTENT_LENGTH, 3) >= MESSAGE_HEADER_OCTETS && data.getInt(CONTENT, 2) == MESSAGE_START &&
            data.getInt(MESSAGE_MARKER, 4) == MESSAGE_MARKER_VALUE;
    }

    private static String getText(WorkOrderData data)
    {
        int header = isStart(data) ? MESSAGE_HEADER_OCTETS : 0;
        return data.getText(CONTENT + header, data.getInt(CONTENT_LENGTH, 3) - header);
    }

    /** Splits the text into fields, up to the number in a details message where the last one is free text. */
    private static String[] getFields(String text)
    {
        return text.split(String.valueOf(FIELD_SEPARATOR), DETAILS_FIELDS);
    }

    /** Fields of the message, or of this fragment of the message */
    protected String[] getFields()
    {
        return getFields(getText());
    }

    /** Message text in this packet, with the separators */
    protected String getText()
    {
        return getText(getData());
    }

    /** Text on a single line */
    static String format(String text)
    {
        return text.replaceAll("\\s+", " ").trim();
    }

    /** Sequence number of this packet */
    public int getSequence()
    {
        return getData().getInt(SEQUENCE, 2);
    }

    /** Sequence number of the last packet that was received from the other end of the session */
    public int getAcknowledgedSequence()
    {
        return getData().getInt(ACKNOWLEDGED_SEQUENCE, 2);
    }

    /** Indicates if the message continues in the packets that follow this first fragment */
    public boolean isFragmented()
    {
        return isStart(getData()) && getMessageLength() > getData().getInt(CONTENT_LENGTH, 3);
    }

    /** Length of the complete message in octets, that is only known from the first fragment. The value is little endian. */
    protected int getMessageLength()
    {
        return getData().getInt(MESSAGE_LENGTH, 1) | getData().getInt(MESSAGE_LENGTH + 1, 1) << 8;
    }

    /** Type and sequence number */
    protected String getStub()
    {
        return getHeader() + " SEQ:" + getSequence();
    }
}
