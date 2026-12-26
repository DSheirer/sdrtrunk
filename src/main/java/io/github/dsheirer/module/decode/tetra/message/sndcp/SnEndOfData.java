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
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SNDCP SN-END OF DATA
 */
public class SnEndOfData extends SndcpMessage
{
    private static final int IMMEDIATE_SERVICE_CHANGE = 4;

    public SnEndOfData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 5;
    }

    public boolean isImmediateServiceChange()
    {
        return getMessage().get(IMMEDIATE_SERVICE_CHANGE);
    }

    @Override
    public String getPduName()
    {
        return "SN-END OF DATA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isImmediateServiceChange())
        {
            sb.append(" IMMEDIATE SERVICE CHANGE");
        }

        describeElements(sb);
    }
}
