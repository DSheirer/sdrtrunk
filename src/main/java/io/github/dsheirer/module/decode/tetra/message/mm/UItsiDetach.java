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
 * Uplink MM U-ITSI DETACH: the mobile is deregistering
 */
public class UItsiDetach extends MmMessage
{
    private static final IntField ADDRESS_EXTENSION = IntField.range(0, 23);
    private static final IntField[] TYPE_2_FIELDS = {ADDRESS_EXTENSION};

    public UItsiDetach(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 4;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public boolean hasAddressExtension()
    {
        return has(ADDRESS_EXTENSION);
    }

    public int getAddressExtensionValue()
    {
        return optional(ADDRESS_EXTENSION);
    }

    @Override
    public String getPduName()
    {
        return "U-ITSI DETACH";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(hasAddressExtension())
        {
            sb.append(" ADDRESS EXTENSION:").append(getAddressExtensionValue() >> 14).append('.')
                .append(getAddressExtensionValue() & 0x3FFF);
        }

        describeElements(sb);
    }
}
