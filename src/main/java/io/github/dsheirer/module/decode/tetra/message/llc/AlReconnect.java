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
 * LLC AL-RECONNECT: advanced link reconnection after cell reselection
 */
public class AlReconnect extends LlcMessage
{
    private static final int ACKNOWLEDGED_SERVICE = 4;
    private static final IntField RECONNECT_REPORT = IntField.range(5, 6);

    public AlReconnect(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public boolean isAcknowledgedService()
    {
        return getMessage().get(ACKNOWLEDGED_SERVICE);
    }

    public int getReconnectReport()
    {
        return getInt(RECONNECT_REPORT);
    }

    @Override
    public String getPduName()
    {
        return "AL-RECONNECT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isAcknowledgedService())
        {
            sb.append(" ACKNOWLEDGED SERVICE");
        }

        sb.append(" RECONNECT REPORT:").append(getReconnectReport());
    }
}
