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

package io.github.dsheirer.module.decode.tetrapol.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetrapol.ChannelProcessor;
import io.github.dsheirer.protocol.Protocol;

/**
 * Base TETRAPOL message.  Each message wraps a binary message and parses its field contents on demand.
 *
 * TETRAPOL transmits each octet least significant bit first while multi-octet fields are most significant octet first.
 * The binary messages are loaded in field order (the bits of each octet are reversed from the transmission order) so
 * that the field definitions follow the octet and bit layouts in the specifications, where bit 8 is the most
 * significant bit of an octet.
 */
public abstract class TetrapolMessage implements IMessage
{
    private final CorrectedBinaryMessage mMessage;
    private final long mTimestamp;
    private boolean mValid;
    private ChannelProcessor.ChannelType mChannelType = ChannelProcessor.ChannelType.UNKNOWN;
    private TetrapolLogicalChannel mLogicalChannel = TetrapolLogicalChannel.UNKNOWN;

    /**
     * Constructs an instance
     * @param message containing the binary content in field order
     * @param timestamp of the message
     * @param valid indicates if the message passed error detection
     */
    protected TetrapolMessage(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        mMessage = message;
        mTimestamp = timestamp;
        mValid = valid;
    }

    /**
     * Message category
     */
    public abstract TetrapolMessageType getMessageType();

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

    /**
     * Sets the channel that carried the message.
     * @param channelType of the channel: control, traffic, or unknown while the channel type is not yet identified
     * @param logicalChannel that carried the message
     */
    public void setChannel(ChannelProcessor.ChannelType channelType, TetrapolLogicalChannel logicalChannel)
    {
        mChannelType = channelType != null ? channelType : ChannelProcessor.ChannelType.UNKNOWN;
        mLogicalChannel = logicalChannel != null ? logicalChannel : TetrapolLogicalChannel.UNKNOWN;
    }

    /**
     * Type of the channel that carried the message.  Direct mode and repeater mode channels have the same frames as a
     * traffic channel (PAS 0001-2 4.3, 4.4) and are identified as traffic channels.
     */
    public ChannelProcessor.ChannelType getChannelType()
    {
        return mChannelType;
    }

    /**
     * Logical channel that carried the message.
     */
    public TetrapolLogicalChannel getLogicalChannel()
    {
        return mLogicalChannel;
    }

    /**
     * Channel label for the message text, for example CONTROL SDCH or TRAFFIC SCH_TI.
     */
    protected String getChannelLabel()
    {
        return mChannelType + " " + mLogicalChannel + " ";
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRAPOL;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    /**
     * Value of the octet at the octet index of the message.
     */
    protected int getOctet(int octetIndex)
    {
        return getMessage().getInt(octetIndex * 8, octetIndex * 8 + 7);
    }

    /**
     * Number of complete octets in the message.
     */
    protected int getOctetCount()
    {
        return getMessage().size() / 8;
    }

    /**
     * Formats the octets as hexadecimal.
     * @param start octet index
     * @param end octet index, exclusive
     */
    protected String toHex(int start, int end)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = start; x < end && x < getOctetCount(); x++)
        {
            sb.append(String.format("%02X", getOctet(x)));
        }

        return sb.toString();
    }

    /**
     * Creates a string builder with the channel label and the error indicator, when invalid.
     */
    protected StringBuilder getMessageBuilder()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getChannelLabel());

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        return sb;
    }
}
