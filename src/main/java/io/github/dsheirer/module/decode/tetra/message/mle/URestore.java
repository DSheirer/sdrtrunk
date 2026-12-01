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
import io.github.dsheirer.module.decode.tetra.message.MleMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * MLE U-RESTORE: call restoration request on a new cell
 */
public class URestore extends MleMessage
{
    private static final int OPTIONAL_START = 3;
    private static final IntField MCC = IntField.range(0, 9);
    private static final IntField MNC = IntField.range(0, 13);
    private static final IntField LOCATION_AREA = IntField.range(0, 13);
    private static final IntField[] TYPE_2_FIELDS = {MCC, MNC, LOCATION_AREA};

    public URestore(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getMcc()
    {
        return optional(MCC);
    }

    public int getMnc()
    {
        return optional(MNC);
    }

    public int getLocationArea()
    {
        return optional(LOCATION_AREA);
    }

    @Override
    public String getPduName()
    {
        return "U-RESTORE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(has(MCC))
        {
            sb.append(" MCC:").append(getMcc());
        }

        if(has(MNC))
        {
            sb.append(" MNC:").append(getMnc());
        }

        if(has(LOCATION_AREA))
        {
            sb.append(" LA:").append(getLocationArea());
        }
    }
}
