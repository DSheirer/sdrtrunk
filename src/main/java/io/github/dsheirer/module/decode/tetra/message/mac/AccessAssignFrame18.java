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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * ACCESS-ASSIGN PDU on the AACH for frame 18: uplink access rights
 */
public class AccessAssignFrame18 extends MacMessage
{
    private static final IntField HEADER = IntField.range(0, 1);
    private static final IntField FIELD_1 = IntField.range(2, 7);
    private static final IntField FIELD_2 = IntField.range(8, 13);

    public AccessAssignFrame18(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getHeader()
    {
        return getInt(HEADER);
    }

    public int getField1()
    {
        return getInt(FIELD_1);
    }

    public int getField2()
    {
        return getInt(FIELD_2);
    }

    @Override
    public String getPduName()
    {
        return "ACCESS-ASSIGN FRAME 18";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" HEADER:").append(getHeader()).append(" FIELD1:").append(getField1())
            .append(" FIELD2:").append(getField2());
    }
}
