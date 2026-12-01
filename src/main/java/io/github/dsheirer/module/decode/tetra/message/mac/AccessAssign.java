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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * ACCESS-ASSIGN PDU on the AACH for frames 1 to 17: downlink usage of the slot and uplink access rights
 */
public class AccessAssign extends MacMessage
{
    private static final IntField HEADER = IntField.range(0, 1);
    private static final IntField FIELD_1 = IntField.range(2, 7);
    private static final IntField FIELD_2 = IntField.range(8, 13);

    public static final int USAGE_UNALLOCATED = 0;
    public static final int USAGE_ASSIGNED_CONTROL = 1;
    public static final int USAGE_COMMON_CONTROL = 2;
    public static final int USAGE_COMMON_AND_ASSIGNED_CONTROL = 3;

    public AccessAssign(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getHeader()
    {
        return getInt(HEADER);
    }

    public int getField1()
    {
        return getInt(FIELD_1);
    }

    public int getField2()
    {
        return getInt(FIELD_2);
    }

    /**
     * Downlink usage marker, where values of 4 and greater identify traffic
     */
    public int getDownlinkUsageMarker()
    {
        return getHeader() == 0 ? USAGE_COMMON_CONTROL : getField1();
    }

    public boolean isDownlinkTraffic()
    {
        return getDownlinkUsageMarker() > USAGE_COMMON_AND_ASSIGNED_CONTROL;
    }

    /**
     * Uplink traffic usage marker, or -1 when the uplink is not assigned to traffic
     */
    public int getUplinkUsageMarker()
    {
        return getHeader() == 3 ? getField2() : -1;
    }

    @Override
    public String getPduName()
    {
        return "ACCESS-ASSIGN";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" DOWNLINK:");

        switch(getDownlinkUsageMarker())
        {
            case USAGE_UNALLOCATED -> sb.append("UNALLOCATED");
            case USAGE_ASSIGNED_CONTROL -> sb.append("ASSIGNED CONTROL");
            case USAGE_COMMON_CONTROL -> sb.append("COMMON CONTROL");
            case USAGE_COMMON_AND_ASSIGNED_CONTROL -> sb.append("COMMON AND ASSIGNED CONTROL");
            default -> sb.append("TRAFFIC USAGE MARKER ").append(getDownlinkUsageMarker());
        }
    }
}
