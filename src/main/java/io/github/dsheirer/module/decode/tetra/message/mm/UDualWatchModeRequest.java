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
 * Uplink MM status sub-PDU: dual watch mode request
 */
public class UDualWatchModeRequest extends MmMessage
{
    private static final IntField STATUS_UPLINK = IntField.range(4, 9);
    private static final IntField ENERGY_SAVING_MODE = IntField.range(10, 12);
    private static final int OPERATING_WITH_TYPE_2_REPEATER = 13;
    private static final int DUAL_WATCH_MODE = 14;

    public UDualWatchModeRequest(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 15;
    }

    public int getStatusUplinkValue()
    {
        return getInt(STATUS_UPLINK);
    }

    public int getEnergySavingModeValue()
    {
        return getInt(ENERGY_SAVING_MODE);
    }

    public EnergySavingMode getEnergySavingMode()
    {
        return EnergySavingMode.fromValue(getEnergySavingModeValue());
    }

    public boolean isOperatingWithType2Repeater()
    {
        return getMessage().get(OPERATING_WITH_TYPE_2_REPEATER);
    }

    public boolean isDualWatchMode()
    {
        return getMessage().get(DUAL_WATCH_MODE);
    }

    @Override
    public String getPduName()
    {
        return "U-DUAL WATCH MODE REQUEST";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" STATUS UPLINK:").append(getStatusUplinkValue());
        sb.append(" ENERGY SAVING MODE:").append(getEnergySavingMode());

        if(isOperatingWithType2Repeater())
        {
            sb.append(" OPERATING WITH TYPE 2 REPEATER");
        }

        sb.append(" DUAL WATCH MODE:").append(isDualWatchMode());
        describeElements(sb);
    }
}
