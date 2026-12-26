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
import io.github.dsheirer.module.decode.ip.Header;

/**
 * Header of a work order packet, that identifies the content type.
 *
 * The protocol isn't documented. The fields are from observed packets to vehicle computers on UDP port 17120. All packets
 * start with 004CCC4A. Session start and acknowledge packets continue with a 16-bit type. Data packets don't have a type
 * there, but have a sequence number instead, so they are recognized by their two length fields.
 */
public class WorkOrderHeader extends Header
{
    static final int SIGNATURE_OCTETS = 4;
    private static final int SIGNATURE = 0x004CCC4A;
    private static final int CONTROL_TYPE = 4;
    private static final int CONTROL_TYPE_ACKNOWLEDGE = 0x0046;
    private static final int CONTROL_TYPE_SESSION_START = 0x0048;
    private static final int DATA_LENGTH = 11;
    private static final int DATA_MARKER = 13;
    private static final int DATA_MARKER_VALUE = 0x66;
    private static final int DATA_CONTENT_LENGTH = 14;
    private static final int DATA_LENGTH_DIFFERENCE = 10;

    private final WorkOrderPacketType mType;

    /**
     * Constructs an instance
     * @param message containing the header
     * @param offset to the header within the message
     */
    public WorkOrderHeader(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
        WorkOrderData data = new WorkOrderData(message, offset);
        setValid(isWorkOrder(message, offset));
        mType = isValid() ? getType(data) : WorkOrderPacketType.UNKNOWN;
    }

    /**
     * Indicates if the message has the signature of a work order packet at the offset.
     */
    public static boolean isWorkOrder(CorrectedBinaryMessage message, int offset)
    {
        WorkOrderData data = new WorkOrderData(message, offset);
        return data.size() >= SIGNATURE_OCTETS && data.getInt(0, SIGNATURE_OCTETS) == SIGNATURE;
    }

    private static WorkOrderPacketType getType(WorkOrderData data)
    {
        if(data.size() >= WorkOrderDataPacket.CONTENT && data.getInt(DATA_MARKER, 1) == DATA_MARKER_VALUE &&
            data.getInt(DATA_LENGTH, 2) <= data.size() - DATA_LENGTH &&
            data.getInt(DATA_CONTENT_LENGTH, 3) == data.getInt(DATA_LENGTH, 2) - DATA_LENGTH_DIFFERENCE)
        {
            return WorkOrderDataPacket.getType(data);
        }

        if(data.size() >= WorkOrderAcknowledge.LENGTH && data.getInt(CONTROL_TYPE, 2) == CONTROL_TYPE_ACKNOWLEDGE)
        {
            return WorkOrderPacketType.ACKNOWLEDGE;
        }

        if(data.size() >= WorkOrderSessionStart.LENGTH && data.getInt(CONTROL_TYPE, 2) == CONTROL_TYPE_SESSION_START)
        {
            return WorkOrderPacketType.SESSION_START;
        }

        return WorkOrderPacketType.UNKNOWN;
    }

    /** Content type of the packet */
    public WorkOrderPacketType getType()
    {
        return mType;
    }

    /** Length of the signature that is common to all packets, in bits */
    @Override
    public int getLength()
    {
        return SIGNATURE_OCTETS * 8;
    }

    @Override
    public String toString()
    {
        return mType.toString();
    }
}
