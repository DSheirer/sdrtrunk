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

package io.github.dsheirer.module.decode.tetra.message.sndcp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SNDCP SN-DATA-PRIORITY INFORMATION
 */
public class SnDataPriorityInformation extends SndcpMessage
{
    private static final IntField SUB_TYPE = IntField.range(4, 7);
    private static final IntField DATA_PRIORITY_DETAILS = IntField.range(8, 31);
    private static final int DEFAULT_PRIORITY_PRESENT = 32;
    private static final IntField DEFAULT_DATA_PRIORITY = IntField.range(0, 3);
    private int mDefaultDataPriorityOffset = -1;

    public SnDataPriorityInformation(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 33;

        if(isDefaultPriorityPresent())
        {
            mDefaultDataPriorityOffset = pointer;
            pointer += 4;
        }
    }

    public int getSubTypeValue()
    {
        return getInt(SUB_TYPE);
    }

    public int getDataPriorityDetailsValue()
    {
        return getInt(DATA_PRIORITY_DETAILS);
    }

    public boolean isDefaultPriorityPresent()
    {
        return getMessage().get(DEFAULT_PRIORITY_PRESENT);
    }

    public int getDefaultDataPriorityValue()
    {
        return mDefaultDataPriorityOffset >= 0 ? getInt(DEFAULT_DATA_PRIORITY, mDefaultDataPriorityOffset) : -1;
    }

    public boolean hasDefaultDataPriority()
    {
        return mDefaultDataPriorityOffset >= 0;
    }

    @Override
    public String getPduName()
    {
        return "SN-DATA-PRIORITY INFORMATION";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SUB TYPE:").append(getSubTypeValue());
        sb.append(" DATA PRIORITY DETAILS:").append(getDataPriorityDetailsValue());

        if(isDefaultPriorityPresent())
        {
            sb.append(" DEFAULT PRIORITY PRESENT");
        }

        if(hasDefaultDataPriority())
        {
            sb.append(" DEFAULT DATA PRIORITY:").append(getDefaultDataPriorityValue());
        }
    }
}
