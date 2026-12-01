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
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMO gateway specific (EN 300 396-5), proprietary or reserved message types, whose content is not parsed
 */
public class DmGatewayOrProprietary extends DmMessage
{
    public DmGatewayOrProprietary(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
    }

    @Override
    public String getPduName()
    {
        return "DM MESSAGE TYPE " + getAddressing().messageType();
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" DATA:").append(toHex(0, length()));
    }
}
