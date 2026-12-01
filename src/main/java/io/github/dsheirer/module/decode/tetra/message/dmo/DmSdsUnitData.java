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
 * DMO DM-SDS UDATA: unacknowledged short data
 */
public class DmSdsUnitData extends DmShortDataMessage
{
    private static final IntField SDS_TIME_REMAINING = IntField.range(0, 3);
    private static final IntField SDS_TRANSACTION_TYPE = IntField.range(4, 4);
    private static final IntField PRIORITY_LEVEL = IntField.range(5, 6);
    private static final int FCS_FLAG = 7;
    private static final int ADDITIONAL_ADDRESSING_FLAG = 8;
    private static final IntField ADDITIONAL_ADDRESS_TYPE = IntField.range(9, 12);

    public DmSdsUnitData(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
        int pointer = 9;

        if(getMessage().get(ADDITIONAL_ADDRESSING_FLAG))
        {
            //Additional address type 1 is the calling party TSI
            pointer += 4 + (getInt(ADDITIONAL_ADDRESS_TYPE) == 1 ? 48 : 0);
        }

        parseShortData(pointer);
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

    public boolean hasFcs()
    {
        return getMessage().get(FCS_FLAG);
    }

    @Override
    public String getPduName()
    {
        return "DM-SDS UDATA";
    }
}
