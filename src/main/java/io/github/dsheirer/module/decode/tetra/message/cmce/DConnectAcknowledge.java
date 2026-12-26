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
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeout;
import io.github.dsheirer.module.decode.tetra.message.type.TransmissionGrant;

/**
 * Downlink CMCE D-CONNECT ACKNOWLEDGE
 */
public class DConnectAcknowledge extends CmceMessage
{
    private static final IntField CALL_TIMEOUT = IntField.range(19, 22);
    private static final IntField TRANSMISSION_GRANT = IntField.range(23, 24);
    private static final int TRANSMISSION_REQUEST_NOT_PERMITTED = 25;
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {NOTIFICATION_INDICATOR};

    public DConnectAcknowledge(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 26;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getCallTimeoutValue()
    {
        return getInt(CALL_TIMEOUT);
    }

    public CallTimeout getCallTimeout()
    {
        return CallTimeout.fromValue(getCallTimeoutValue());
    }

    public int getTransmissionGrantValue()
    {
        return getInt(TRANSMISSION_GRANT);
    }

    public TransmissionGrant getTransmissionGrant()
    {
        return TransmissionGrant.fromValue(getTransmissionGrantValue());
    }

    public boolean isTransmissionRequestNotPermitted()
    {
        return getMessage().get(TRANSMISSION_REQUEST_NOT_PERMITTED);
    }

    public boolean hasNotificationIndicator()
    {
        return has(NOTIFICATION_INDICATOR);
    }

    public int getNotificationIndicatorValue()
    {
        return optional(NOTIFICATION_INDICATOR);
    }

    @Override
    public String getPduName()
    {
        return "D-CONNECT ACKNOWLEDGE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" CALL TIMEOUT:").append(getCallTimeout());
        sb.append(" TRANSMISSION GRANT:").append(getTransmissionGrant());

        if(isTransmissionRequestNotPermitted())
        {
            sb.append(" TRANSMISSION REQUEST NOT PERMITTED");
        }

        if(hasNotificationIndicator())
        {
            sb.append(" NOTIFICATION INDICATOR:").append(getNotificationIndicatorValue());
        }

        describeElements(sb);
    }
}
