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

package io.github.dsheirer.module.decode.tetra.message.mm;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Uplink MM U-MM STATUS for a status value without a specific sub-PDU
 */
public class UMmStatus extends MmMessage
{
    private static final IntField STATUS_UPLINK = IntField.range(4, 9);

    public UMmStatus(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getStatusUplinkValue()
    {
        return getInt(STATUS_UPLINK);
    }

    @Override
    public String getPduName()
    {
        return "U-MM STATUS";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" STATUS UPLINK:").append(getStatusUplinkValue());
    }
}
