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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SDS-REPORT PDU: delivery report for an SDS-TL message
 */
public class SdsReport extends SdsTlMessage
{
    private static final int ACKNOWLEDGEMENT_REQUIRED = 12;
    private static final IntField DELIVERY_STATUS = IntField.range(16, 23);
    private static final IntField MESSAGE_REFERENCE = IntField.range(24, 31);

    public SdsReport(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public boolean isAcknowledgementRequired()
    {
        return getMessage().get(ACKNOWLEDGEMENT_REQUIRED);
    }

    public int getDeliveryStatus()
    {
        return getInt(DELIVERY_STATUS);
    }

    public int getMessageReference()
    {
        return getInt(MESSAGE_REFERENCE);
    }

    @Override
    public String getPduName()
    {
        return "SDS-REPORT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" REFERENCE:").append(getMessageReference()).append(" DELIVERY STATUS:").append(getDeliveryStatus());
    }
}
