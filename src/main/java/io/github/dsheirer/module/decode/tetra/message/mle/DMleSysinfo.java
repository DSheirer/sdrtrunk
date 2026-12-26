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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;

/**
 * D-MLE-SYSINFO: location area, subscriber class and BS service details broadcast within the MAC SYSINFO PDU
 */
public class DMleSysinfo extends TetraMessage
{
    private static final IntField LOCATION_AREA = IntField.range(0, 13);
    private static final IntField SUBSCRIBER_CLASS = IntField.range(14, 29);
    private static final IntField BS_SERVICE_DETAILS = IntField.range(30, 41);

    public DMleSysinfo(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getLocationArea()
    {
        return getInt(LOCATION_AREA);
    }

    public int getSubscriberClass()
    {
        return getInt(SUBSCRIBER_CLASS);
    }

    public BsServiceDetails getBsServiceDetails()
    {
        return new BsServiceDetails(getInt(BS_SERVICE_DETAILS));
    }

    @Override
    public String getPduName()
    {
        return "D-MLE-SYSINFO";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" LA:").append(getLocationArea()).append(" SUBSCRIBER CLASS:")
            .append(Integer.toHexString(getSubscriberClass()).toUpperCase()).append(' ').append(getBsServiceDetails());
    }
}
