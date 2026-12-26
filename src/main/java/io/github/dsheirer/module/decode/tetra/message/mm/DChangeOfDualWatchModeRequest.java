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
import io.github.dsheirer.module.decode.tetra.message.type.EnergySavingInformation;

/**
 * Downlink MM status sub-PDU: change of dual watch mode request
 */
public class DChangeOfDualWatchModeRequest extends MmMessage
{
    private static final IntField STATUS_DOWNLINK = IntField.range(4, 9);
    private static final IntField ENERGY_SAVING_INFORMATION = IntField.range(10, 23);
    private static final IntField DUAL_WATCH_CHANGE_REASON = IntField.range(24, 26);
    private static final IntField SCCH_INFORMATION = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {SCCH_INFORMATION};

    public DChangeOfDualWatchModeRequest(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 35;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getStatusDownlinkValue()
    {
        return getInt(STATUS_DOWNLINK);
    }

    public int getEnergySavingInformationValue()
    {
        return getInt(ENERGY_SAVING_INFORMATION);
    }

    public EnergySavingInformation getEnergySavingInformation()
    {
        return new EnergySavingInformation(getEnergySavingInformationValue());
    }

    public int getDualWatchChangeReasonValue()
    {
        return getInt(DUAL_WATCH_CHANGE_REASON);
    }

    public boolean hasScchInformation()
    {
        return has(SCCH_INFORMATION);
    }

    public int getScchInformationValue()
    {
        return optional(SCCH_INFORMATION);
    }

    @Override
    public String getPduName()
    {
        return "D-CHANGE OF DUAL WATCH MODE REQUEST";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" STATUS DOWNLINK:").append(getStatusDownlinkValue());
        sb.append(" ").append(getEnergySavingInformation());
        sb.append(" DUAL WATCH CHANGE REASON:").append(getDualWatchChangeReasonValue());

        if(hasScchInformation())
        {
            sb.append(" SCCH INFORMATION:").append(getScchInformationValue());
        }

        describeElements(sb);
    }
}
