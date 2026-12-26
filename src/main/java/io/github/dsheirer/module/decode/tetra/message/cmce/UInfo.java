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

package io.github.dsheirer.module.decode.tetra.message.cmce;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.Modify;

/**
 * Uplink CMCE U-INFO
 */
public class UInfo extends CmceMessage
{
    private static final int POLL_RESPONSE = 19;
    private static final IntField MODIFY = IntField.range(0, 8);
    private static final IntField[] TYPE_2_FIELDS = {MODIFY};

    public UInfo(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 20;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public boolean isPollResponse()
    {
        return getMessage().get(POLL_RESPONSE);
    }

    public boolean hasModify()
    {
        return has(MODIFY);
    }

    public int getModifyValue()
    {
        return optional(MODIFY);
    }

    public Modify getModify()
    {
        return new Modify(getModifyValue());
    }

    @Override
    public String getPduName()
    {
        return "U-INFO";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isPollResponse())
        {
            sb.append(" POLL RESPONSE");
        }

        if(hasModify())
        {
            sb.append(" ").append(getModify());
        }

        describeElements(sb);
    }
}
