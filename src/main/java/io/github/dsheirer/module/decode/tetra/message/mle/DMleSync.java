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
 * D-MLE-SYNC: network identity broadcast within the MAC SYNC PDU
 */
public class DMleSync extends TetraMessage
{
    private static final IntField MCC = IntField.range(0, 9);
    private static final IntField MNC = IntField.range(10, 23);
    private static final IntField NEIGHBOUR_CELL_BROADCAST = IntField.range(24, 25);
    private static final IntField CELL_LOAD = IntField.range(26, 27);
    private static final int LATE_ENTRY = 28;

    public DMleSync(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getMcc()
    {
        return getInt(MCC);
    }

    public int getMnc()
    {
        return getInt(MNC);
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

    @Override
    public String getPduName()
    {
        return "D-MLE-SYNC";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" MCC:").append(getMcc()).append(" MNC:").append(getMnc())
            .append(" CELL LOAD:").append(getCellLoad());

        if(isLateEntrySupported())
        {
            sb.append(" LATE ENTRY");
        }
    }
}
