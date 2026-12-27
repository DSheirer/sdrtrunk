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

package io.github.dsheirer.module.decode.dstar.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.Collections;
import java.util.List;

/**
 * Base D-STAR message
 */
public abstract class DSTARMessage implements IMessage
{
    private final CorrectedBinaryMessage mMessage;
    private final long mTimestamp;
    private final boolean mValid;

    /**
     * Constructs an instance
     * @param message binary content
     * @param timestamp of the message
     * @param valid true if the message passed error detection
     */
    protected DSTARMessage(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        mMessage = message;
        mTimestamp = timestamp;
        mValid = valid;
    }

    /**
     * Message type
     */
    public abstract DSTARMessageType getMessageType();

    /**
     * Binary message content
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    @Override
    public long getTimestamp()
    {
        return mTimestamp;
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.DSTAR;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    /**
     * Converts bytes to text, showing each non-printable character as a period.
     */
    protected static String toText(byte[] data, int offset, int length)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = offset; x < offset + length; x++)
        {
            int value = data[x] & 0xFF;
            sb.append(value >= 0x20 && value < 0x7F ? (char)value : (value == 0 ? ' ' : '.'));
        }

        return sb.toString();
    }
}
