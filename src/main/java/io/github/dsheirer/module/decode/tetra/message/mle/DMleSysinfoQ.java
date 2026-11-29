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
import io.github.dsheirer.module.decode.tetra.message.type.MleCellLoad;

/**
 * D-MLE-SYSINFO-Q: broadcast within the MAC SYSINFO-Q PDU on QAM channels
 */
public class DMleSysinfoQ extends TetraMessage
{
    private static final IntField NEIGHBOUR_CELL_BROADCAST = IntField.range(0, 1);
    private static final IntField CELL_LOAD = IntField.range(2, 3);
    private static final int LATE_ENTRY = 4;
    private static final IntField LOCATION_AREA = IntField.range(5, 18);
    private static final IntField SUBSCRIBER_CLASS = IntField.range(19, 34);
    private static final IntField BS_SERVICE_DETAILS = IntField.range(35, 46);

    public DMleSysinfoQ(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNeighbourCellBroadcast()
    {
        return getInt(NEIGHBOUR_CELL_BROADCAST);
    }

    public MleCellLoad getCellLoad()
    {
        return MleCellLoad.fromValue(getInt(CELL_LOAD));
    }

    public boolean isLateEntrySupported()
    {
        return getMessage().get(LATE_ENTRY);
    }

    public int getLocationArea()
    {
        return getInt(LOCATION_AREA);
    }

    public int getSubscriberClass()
    {
        return getInt(SUBSCRIBER_CLASS);
    }

    public BsServiceDetails getBsServiceDetails()
    {
        return new BsServiceDetails(getInt(BS_SERVICE_DETAILS));
    }

    @Override
    public String getPduName()
    {
        return "D-MLE-SYSINFO-Q";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" LA:").append(getLocationArea()).append(' ').append(getBsServiceDetails());
    }
}
