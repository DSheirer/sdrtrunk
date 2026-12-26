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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * User defined data types 1, 2 and 3 (16, 32 and 64 bits) whose content is defined by the network or application
 */
public class SdsUserDefinedData extends SdsMessage
{
    public SdsUserDefinedData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public String getHex()
    {
        return toHex(0, length());
    }

    @Override
    public String getPduName()
    {
        return "SDS DATA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(':').append(getHex());
    }
}
