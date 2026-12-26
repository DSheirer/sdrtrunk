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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.EnergySavingMode;

/**
 * Uplink MM status sub-PDU: terminating dual watch mode request
 */
public class UTerminatingDualWatchModeRequest extends MmMessage
{
    private static final IntField STATUS_UPLINK = IntField.range(4, 9);
    private static final IntField ENERGY_SAVING_MODE = IntField.range(0, 2);
    private static final IntField[] TYPE_2_FIELDS = {ENERGY_SAVING_MODE};

    public UTerminatingDualWatchModeRequest(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 18;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getStatusUplinkValue()
    {
        return getInt(STATUS_UPLINK);
    }

    public boolean hasEnergySavingMode()
    {
        return has(ENERGY_SAVING_MODE);
    }

    public int getEnergySavingModeValue()
    {
        return optional(ENERGY_SAVING_MODE);
    }

    public EnergySavingMode getEnergySavingMode()
    {
        return EnergySavingMode.fromValue(getEnergySavingModeValue());
    }

    @Override
    public String getPduName()
    {
        return "U-TERMINATING DUAL WATCH MODE REQUEST";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" STATUS UPLINK:").append(getStatusUplinkValue());

        if(hasEnergySavingMode())
        {
            sb.append(" ENERGY SAVING MODE:").append(getEnergySavingMode());
        }

        describeElements(sb);
    }
}
