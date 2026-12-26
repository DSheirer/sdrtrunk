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
 * D-MLE-SYNC-DA: broadcast within the MAC SYNC-DA PDU on direct access (QAM) carriers
 */
public class DMleSyncDa extends TetraMessage
{
    private static final IntField MCC = IntField.range(0, 9);
    private static final IntField MNC = IntField.range(10, 23);
    private static final IntField CELL_LOAD = IntField.range(24, 26);
    private static final IntField SUBSCRIBER_CLASS = IntField.range(27, 42);
    private static final IntField BS_SERVICE_DETAILS = IntField.range(43, 49);

    public DMleSyncDa(CorrectedBinaryMessage message, TetraContext context)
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

    public int getCellLoad()
    {
        return getInt(CELL_LOAD);
    }

    public int getSubscriberClass()
    {
        return getInt(SUBSCRIBER_CLASS);
    }

    public int getBsServiceDetails()
    {
        return getInt(BS_SERVICE_DETAILS);
    }

    @Override
    public String getPduName()
    {
        return "D-MLE-SYNC-DA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" MCC:").append(getMcc()).append(" MNC:").append(getMnc());
    }
}
