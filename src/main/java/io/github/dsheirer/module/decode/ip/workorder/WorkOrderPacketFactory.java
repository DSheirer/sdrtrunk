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

/**
 * Creates the packet class for each work order content type
 */
public class WorkOrderPacketFactory
{
    /** UDP port that both ends of a session use */
    public static final int UDP_PORT = 17120;

    private WorkOrderPacketFactory()
    {
    }

    /**
     * Creates a packet
     * @param message containing a packet that has the work order signature
     * @param offset to the packet
     */
    public static WorkOrderPacket create(CorrectedBinaryMessage message, int offset)
    {
        WorkOrderHeader header = new WorkOrderHeader(message, offset);

        return switch(header.getType())
        {
            case SESSION_START -> new WorkOrderSessionStart(header, message, offset);
            case ACKNOWLEDGE -> new WorkOrderAcknowledge(header, message, offset);
            case DETAILS -> new WorkOrderDetails(header, message, offset);
            case DETAILS_CONTINUED -> new WorkOrderDetailsContinued(header, message, offset);
            case STATUS -> new WorkOrderStatus(header, message, offset);
            case UNKNOWN -> new UnknownWorkOrderPacket(header, message, offset);
        };
    }
}
