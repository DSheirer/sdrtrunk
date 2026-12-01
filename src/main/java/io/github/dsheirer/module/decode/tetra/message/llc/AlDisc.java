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
 * LLC AL-DISC: advanced link disconnection
 */
public class AlDisc extends LlcMessage
{
    private static final int ACKNOWLEDGED_SERVICE = 4;
    private static final IntField ADVANCED_LINK_NUMBER = IntField.range(5, 6);
    private static final IntField REPORT = IntField.range(7, 9);

    public AlDisc(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public boolean isAcknowledgedService()
    {
        return getMessage().get(ACKNOWLEDGED_SERVICE);
    }

    public int getAdvancedLinkNumber()
    {
        return getInt(ADVANCED_LINK_NUMBER);
    }

    public int getReport()
    {
        return getInt(REPORT);
    }

    @Override
    public String getPduName()
    {
        return "AL-DISC";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isAcknowledgedService())
        {
            sb.append(" ACKNOWLEDGED SERVICE");
        }

        sb.append(" ADVANCED LINK NUMBER:").append(getAdvancedLinkNumber());
        sb.append(" REPORT:").append(getReport());
    }
}
