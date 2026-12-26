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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;

/**
 * D-MLE-SYSINFO-DA: broadcast within the MAC SYSINFO-DA PDU on direct access (QAM) carriers
 */
public class DMleSysinfoDa extends TetraMessage
{
    private static final IntField NEIGHBOUR_CELL_BROADCAST = IntField.range(0, 1);
    private static final IntField CELL_LOAD = IntField.range(2, 4);
    private static final int LATE_ENTRY = 7;
    private static final int SUBSCRIBER_CLASS_INCLUDED = 8;
    private static final IntField SUBSCRIBER_CLASS_OR_LOCATION_AREA = IntField.range(9, 24);
    private static final IntField LOCATION_AREA = IntField.range(9, 22);

    public DMleSysinfoDa(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNeighbourCellBroadcast()
    {
        return getInt(NEIGHBOUR_CELL_BROADCAST);
    }

    public int getCellLoad()
    {
        return getInt(CELL_LOAD);
    }

    public boolean isLateEntrySupported()
    {
        return getMessage().get(LATE_ENTRY);
    }

    /**
     * Location area, or -1 when the subscriber class is sent instead
     */
    public int getLocationArea()
    {
        return !getMessage().get(SUBSCRIBER_CLASS_INCLUDED) ? getInt(LOCATION_AREA) : -1;
    }

    /**
     * Subscriber class, or -1 when the location area is sent instead
     */
    public int getSubscriberClass()
    {
        return getMessage().get(SUBSCRIBER_CLASS_INCLUDED) ? getInt(SUBSCRIBER_CLASS_OR_LOCATION_AREA) : -1;
    }

    @Override
    public String getPduName()
    {
        return "D-MLE-SYSINFO-DA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(getLocationArea() >= 0)
        {
            sb.append(" LA:").append(getLocationArea());
        }
        else
        {
            sb.append(" SUBSCRIBER CLASS:").append(Integer.toHexString(getSubscriberClass()).toUpperCase());
        }
    }
}
