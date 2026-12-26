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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SNDCP SN-DATA-PRIORITY ACKNOWLEDGEMENT
 */
public class SnDataPriorityAcknowledgement extends SndcpMessage
{
    private static final IntField SUB_TYPE = IntField.range(4, 7);
    private static final int REQUEST_ACCEPTED = 8;
    private static final IntField DATA_PRIORITY_DETAILS = IntField.range(9, 32);
    private static final IntField DEFAULT_DATA_PRIORITY = IntField.range(33, 36);

    public SnDataPriorityAcknowledgement(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getSubTypeValue()
    {
        return getInt(SUB_TYPE);
    }

    public boolean isRequestAccepted()
    {
        return getMessage().get(REQUEST_ACCEPTED);
    }

    public int getDataPriorityDetailsValue()
    {
        return getInt(DATA_PRIORITY_DETAILS);
    }

    public int getDefaultDataPriorityValue()
    {
        return getInt(DEFAULT_DATA_PRIORITY);
    }

    @Override
    public String getPduName()
    {
        return "SN-DATA-PRIORITY ACKNOWLEDGEMENT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SUB TYPE:").append(getSubTypeValue());

        if(isRequestAccepted())
        {
            sb.append(" REQUEST ACCEPTED");
        }

        sb.append(" DATA PRIORITY DETAILS:").append(getDataPriorityDetailsValue());
        sb.append(" DEFAULT DATA PRIORITY:").append(getDefaultDataPriorityValue());
    }
}
