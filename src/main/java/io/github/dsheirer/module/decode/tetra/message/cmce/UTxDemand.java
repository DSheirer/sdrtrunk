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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.TxDemandPriority;

/**
 * Uplink CMCE U-TX DEMAND: request to transmit
 */
public class UTxDemand extends CmceMessage
{
    private static final IntField TX_DEMAND_PRIORITY = IntField.range(19, 20);
    private static final int END_TO_END_ENCRYPTED = 21;

    public UTxDemand(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 23;
    }

    public int getTxDemandPriorityValue()
    {
        return getInt(TX_DEMAND_PRIORITY);
    }

    public TxDemandPriority getTxDemandPriority()
    {
        return TxDemandPriority.fromValue(getTxDemandPriorityValue());
    }

    public boolean isEndToEndEncrypted()
    {
        return getMessage().get(END_TO_END_ENCRYPTED);
    }

    @Override
    public String getPduName()
    {
        return "U-TX DEMAND";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" TX DEMAND PRIORITY:").append(getTxDemandPriority());

        if(isEndToEndEncrypted())
        {
            sb.append(" END TO END ENCRYPTED");
        }

        describeElements(sb);
    }
}
