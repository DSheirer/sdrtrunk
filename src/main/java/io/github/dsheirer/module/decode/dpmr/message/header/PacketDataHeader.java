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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Packet data (Type 3) header (FS4, clause 5.4): packet data frames follow.  The message information (MI_TYPE = 3) gives the data frame size and the number of data frames.
 */
public class PacketDataHeader extends HeaderMessage
{
    private static final IntField FRAME_SIZE = IntField.length4(64);
    private static final IntField FRAME_COUNT = IntField.length4(68);
    private static final int[] DATA_BITS = {288, 672, 1056, 1440};

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public PacketDataHeader(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.PACKET_DATA_HEADER;
    }

    /**
     * Indicates if the message information carries the packet data frame size and count (MI_TYPE = 3).
     */
    public boolean hasPacketParameters()
    {
        return getMessageInformationType() == 3 && getMessage().getInt(FRAME_SIZE) < 4 &&
            getMessage().getInt(FRAME_COUNT) < 8;
    }

    /**
     * Data bits in each packet data frame (288, 672, 1056 or 1440).
     */
    public int getFrameDataLength()
    {
        return DATA_BITS[getMessage().getInt(FRAME_SIZE) & 0x3];
    }

    /**
     * Number of packet data frames (1 - 8).
     */
    public int getFrameCount()
    {
        return (getMessage().getInt(FRAME_COUNT) & 0x7) + 1;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        appendCommon(sb);

        if(hasPacketParameters())
        {
            sb.append(" FRAMES:").append(getFrameCount()).append(" FRAME DATA BITS:").append(getFrameDataLength());
        }

        return sb.toString();
    }
}
