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

package io.github.dsheirer.module.decode.tetra.message.llc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * LLC BL-ADATA: basic link acknowledgement and acknowledged data
 */
public class BlAData extends BasicLinkMessage
{
    private static final IntField N_R = IntField.range(4, 4);
    private static final IntField N_S = IntField.range(5, 5);

    public BlAData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNR()
    {
        return getInt(N_R);
    }

    public int getNS()
    {
        return getInt(N_S);
    }

    @Override
    public int getSduStart()
    {
        return 6;
    }

    @Override
    public String getPduName()
    {
        return "BL-ADATA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" N R:").append(getNR());
        sb.append(" N S:").append(getNS());
    }
}
