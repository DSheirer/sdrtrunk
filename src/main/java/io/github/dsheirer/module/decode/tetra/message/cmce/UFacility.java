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
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * CMCE U-FACILITY: supplementary service content (EN 300 392-9 and following)
 */
public class UFacility extends CmceMessage
{

    public UFacility(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    public boolean hasCallIdentifierField()
    {
        return false;
    }

    @Override
    public String getPduName()
    {
        return "U-FACILITY";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" FACILITY:").append(getFacility());
    }

    /**
     * Supplementary service content as hexadecimal
     */
    public String getFacility()
    {
        return toHex(5, length() - 5);
    }
}
