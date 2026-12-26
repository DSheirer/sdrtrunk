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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.ip.IPacket;
import io.github.dsheirer.module.decode.ip.Packet;
import java.util.List;

/**
 * Base class for packets of the work order protocol
 */
public abstract class WorkOrderPacket extends Packet
{
    private final WorkOrderHeader mHeader;
    private final WorkOrderData mData;

    protected WorkOrderPacket(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
        mHeader = header;
        mData = new WorkOrderData(message, offset);
    }

    WorkOrderData getData()
    {
        return mData;
    }

    /** Content type of the packet */
    public WorkOrderPacketType getType()
    {
        return mHeader.getType();
    }

    @Override
    public WorkOrderHeader getHeader()
    {
        return mHeader;
    }

    /** The packet classes parse all of the content */
    @Override
    public IPacket getPayload()
    {
        return null;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }
}
