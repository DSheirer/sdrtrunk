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
 * Acknowledges a data packet from the other end of the session
 */
public class WorkOrderAcknowledge extends WorkOrderSessionPacket
{
    static final int LENGTH = 22;
    private static final int ACKNOWLEDGED_SEQUENCE = 20;

    WorkOrderAcknowledge(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(header, message, offset);
    }

    /** Sequence number of the last packet that was received */
    public int getAcknowledgedSequence()
    {
        return getData().getInt(ACKNOWLEDGED_SEQUENCE, 2);
    }

    @Override
    public String toString()
    {
        return getHeader() + " ACK:" + getAcknowledgedSequence() + " SESSION:" + getSession();
    }
}
