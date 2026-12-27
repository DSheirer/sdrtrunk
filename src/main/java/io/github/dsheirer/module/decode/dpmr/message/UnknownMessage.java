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

package io.github.dsheirer.module.decode.dpmr.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Message that failed error detection or that has an unrecognized type.
 */
public class UnknownMessage extends DPMRMessage
{
    /**
     * Kind of the reserved value of a message with a reserved message type
     */
    public static final String MESSAGE_TYPE = "Message Type";

    /**
     * Kind of the reserved value of a broadcast with a reserved broadcast type
     */
    public static final String BROADCAST_TYPE = "Broadcast Type";

    private final String mDescription;
    private final String mKind;
    private final int mValue;

    /**
     * Constructs an instance
     * @param message binary content
     * @param timestamp of the frame
     * @param valid true if the message passed error detection
     * @param description of the frame
     */
    public UnknownMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, String description)
    {
        this(message, timestamp, valid, description, null, -1);
    }

    /**
     * Constructs an instance for a message with a reserved type value
     * @param kind of the reserved value, e.g. MESSAGE_TYPE, or null
     * @param value that is reserved, or -1
     */
    public UnknownMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, String description,
                          String kind, int value)
    {
        super(message, timestamp, valid);
        mDescription = description;
        mKind = kind;
        mValue = value;
    }

    /**
     * Kind of the reserved value that makes this message unknown, e.g. MESSAGE_TYPE, or null when it isn't one
     */
    public String getKind()
    {
        return mKind;
    }

    /**
     * Reserved value that makes this message unknown, or -1
     */
    public int getValue()
    {
        return mValue;
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.UNKNOWN;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" ").append(mDescription);

        if(getMessage() != null)
        {
            sb.append(" ").append(getMessage().toHexString());
        }

        return sb.toString();
    }
}
