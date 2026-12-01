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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMO DM-SDS OCCUPIED: channel occupied by a short data transaction
 */
public class DmSdsOccupied extends DmMessage
{
    private static final IntField SDS_TIME_REMAINING = IntField.range(0, 3);
    private static final IntField SDS_TRANSACTION_TYPE = IntField.range(4, 4);
    private static final IntField PRIORITY_LEVEL = IntField.range(5, 6);

    public DmSdsOccupied(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
    }

    public int getSdsTimeRemaining()
    {
        return getInt(SDS_TIME_REMAINING);
    }

    public int getSdsTransactionType()
    {
        return getInt(SDS_TRANSACTION_TYPE);
    }

    public int getPriorityLevel()
    {
        return getInt(PRIORITY_LEVEL);
    }

    @Override
    public String getPduName()
    {
        return "DM-SDS OCCUPIED";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SDS TIME REMAINING:").append(getSdsTimeRemaining());
        sb.append(" SDS TRANSACTION TYPE:").append(getSdsTransactionType());
        sb.append(" PRIORITY LEVEL:").append(getPriorityLevel());
    }
}
