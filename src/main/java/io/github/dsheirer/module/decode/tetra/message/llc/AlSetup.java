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
 * LLC AL-SETUP: advanced link set-up or reset
 */
public class AlSetup extends LlcMessage
{
    private static final int ACKNOWLEDGED_SERVICE = 4;
    private static final IntField ADVANCED_LINK_NUMBER = IntField.range(5, 6);
    private static final IntField MAXIMUM_TL_SDU_LENGTH = IntField.range(7, 9);
    private static final int MULTISLOT_CONNECTION = 10;
    private static final int ASYMMETRIC_LINK = 11;

    public AlSetup(CorrectedBinaryMessage message, TetraContext context)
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

    public int getMaximumTlSduLength()
    {
        return getInt(MAXIMUM_TL_SDU_LENGTH);
    }

    public boolean isMultislotConnection()
    {
        return getMessage().get(MULTISLOT_CONNECTION);
    }

    public boolean isAsymmetricLink()
    {
        return getMessage().get(ASYMMETRIC_LINK);
    }

    @Override
    public String getPduName()
    {
        return "AL-SETUP";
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
        sb.append(" MAXIMUM TL SDU LENGTH:").append(getMaximumTlSduLength());
        sb.append(" MULTISLOT CONNECTION:").append(isMultislotConnection());
        sb.append(" ASYMMETRIC LINK:").append(isAsymmetricLink());
    }
}
