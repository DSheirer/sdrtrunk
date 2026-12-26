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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCode;

/**
 * Base message frame: the 72-bit message information (MI), header information (HI) or appended data (DI) field.  The
 * field starts with the 4-bit message type (MT) that identifies the message.
 */
public abstract class MessageFrame extends DPMRMessage
{
    public static final int MT_COMMUNICATIONS_START = 0x0;
    public static final int MT_CONNECTION_REQUEST = 0x1;
    public static final int MT_DISCONNECT_REQUEST = 0x2;
    public static final int MT_ACKNOWLEDGEMENT = 0x3;
    public static final int MT_MAINTENANCE_SYSTEM_REQUEST = 0x4;
    public static final int MT_SYSTEM_REQUEST_ACKNOWLEDGEMENT = 0x5;
    public static final int MT_SYSTEM_DELIVERY = 0x6;
    public static final int MT_STATUS_POLLING_RESPONSE = 0x7;
    public static final int MT_STATUS_POLLING_REQUEST = 0x8;
    public static final int MT_BS_COMMAND = 0x9;
    public static final int MT_BS_ACCESS = 0xA;
    public static final int MT_BROADCAST = 0xB;
    public static final int MT_AHOY_RANDOM_ACCESS = 0xC;
    public static final int MT_UDT_HEADER = 0xE;
    public static final int MT_APPENDED_DATA = 0xF;
    private static final IntField MESSAGE_TYPE = IntField.length4(0);
    private final int mChannelCode;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1 when not available
     */
    protected MessageFrame(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid);
        mChannelCode = channelCode;
    }

    /**
     * Message type (MT) field value from the message.
     */
    public static int getMessageTypeCode(CorrectedBinaryMessage message)
    {
        return message.getInt(MESSAGE_TYPE);
    }

    /**
     * Message type (MT) field value
     */
    public int getMessageTypeCode()
    {
        return getMessageTypeCode(getMessage());
    }

    /**
     * Channel code number (0 - 63) received with the frame, or -1 when not available or unrecognized.
     */
    public int getChannelCode()
    {
        return mChannelCode < 0 ? -1 : DPMRChannelCode.getCodeNumber(mChannelCode);
    }

    /**
     * Number of Appended_Data frames that immediately follow this frame.  Default is none.
     */
    public int getAppendedDataCount()
    {
        return 0;
    }

    /**
     * Message prefix with the channel code.
     */
    @Override
    protected StringBuilder getMessageBuilder()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        if(getChannelCode() >= 0)
        {
            sb.append("CC:").append(getChannelCode()).append(" ");
        }

        sb.append(getMessageType());
        return sb;
    }
}
