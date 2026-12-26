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
 * Downlink MM D-ATTACH/DETACH GROUP IDENTITY ACKNOWLEDGEMENT
 */
public class DAttachDetachGroupIdentityAcknowledgement extends MmMessage
{
    private static final int REJECTED = 4;

    public DAttachDetachGroupIdentityAcknowledgement(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 6;
    }

    public boolean isRejected()
    {
        return getMessage().get(REJECTED);
    }

    @Override
    public String getPduName()
    {
        return "D-ATTACH/DETACH GROUP IDENTITY ACKNOWLEDGEMENT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isRejected())
        {
            sb.append(" REJECTED");
        }

        describeElements(sb);
    }
}
