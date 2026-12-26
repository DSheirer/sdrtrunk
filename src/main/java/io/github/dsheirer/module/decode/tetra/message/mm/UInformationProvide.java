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
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * MM security PDU U-INFORMATION PROVIDE (contents defined in EN 300 392-7)
 */
public class UInformationProvide extends MmMessage
{

    public UInformationProvide(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    public String getPduName()
    {
        return "U-INFORMATION PROVIDE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" CONTENT:").append(getContent());
    }

    /**
     * PDU content following the PDU type, as hexadecimal
     */
    public String getContent()
    {
        return toHex(4, length() - 4);
    }
}
