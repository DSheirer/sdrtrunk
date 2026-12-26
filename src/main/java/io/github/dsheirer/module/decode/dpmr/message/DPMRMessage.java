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
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;

/**
 * Base dPMR message.  Each message type has a parser class that parses its fields on demand from the binary message.
 */
public abstract class DPMRMessage implements IMessage
{
    private final CorrectedBinaryMessage mMessage;
    private final long mTimestamp;
    private boolean mValid;

    /**
     * Constructs an instance
     * @param message binary content (error corrected)
     * @param timestamp of the frame
     * @param valid true if the message content passed error detection
     */
    protected DPMRMessage(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        mMessage = message;
        mTimestamp = timestamp;
        mValid = valid;
    }

    /**
     * Message type
     */
    public abstract DPMRMessageType getMessageType();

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

    /**
     * Sets the valid flag
     */
    public void setValid(boolean valid)
    {
        mValid = valid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.DPMR;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    /**
     * Message prefix with the CRC status and the message type.
     */
    protected StringBuilder getMessageBuilder()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        sb.append(getMessageType());
        return sb;
    }
}
