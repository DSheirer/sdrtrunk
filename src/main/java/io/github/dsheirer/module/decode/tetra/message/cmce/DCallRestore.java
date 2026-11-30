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
import io.github.dsheirer.module.decode.tetra.message.type.CallStatus;
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeout;
import io.github.dsheirer.module.decode.tetra.message.type.Modify;
import io.github.dsheirer.module.decode.tetra.message.type.TransmissionGrant;

/**
 * Downlink CMCE D-CALL RESTORE: call restoration after cell reselection
 */
public class DCallRestore extends CmceMessage
{
    private static final IntField TRANSMISSION_GRANT = IntField.range(19, 20);
    private static final int TRANSMISSION_REQUEST_NOT_PERMITTED = 21;
    private static final int RESET_CALL_TIMEOUT = 22;
    private static final IntField NEW_CALL_IDENTIFIER = IntField.range(0, 13);
    private static final IntField CALL_TIMEOUT = IntField.range(0, 3);
    private static final IntField CALL_STATUS = IntField.range(0, 2);
    private static final IntField MODIFY = IntField.range(0, 8);
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {NEW_CALL_IDENTIFIER, CALL_TIMEOUT, CALL_STATUS, MODIFY,
        NOTIFICATION_INDICATOR};

    public DCallRestore(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 23;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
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

    public boolean isResetCallTimeout()
    {
        return getMessage().get(RESET_CALL_TIMEOUT);
    }

    public boolean hasNewCallIdentifier()
    {
        return has(NEW_CALL_IDENTIFIER);
    }

    public int getNewCallIdentifierValue()
    {
        return optional(NEW_CALL_IDENTIFIER);
    }

    public boolean hasCallTimeout()
    {
        return has(CALL_TIMEOUT);
    }

    public int getCallTimeoutValue()
    {
        return optional(CALL_TIMEOUT);
    }

    public CallTimeout getCallTimeout()
    {
        return CallTimeout.fromValue(getCallTimeoutValue());
    }

    public boolean hasCallStatus()
    {
        return has(CALL_STATUS);
    }

    public int getCallStatusValue()
    {
        return optional(CALL_STATUS);
    }

    public CallStatus getCallStatus()
    {
        return CallStatus.fromValue(getCallStatusValue());
    }

    public boolean hasModify()
    {
        return has(MODIFY);
    }

    public int getModifyValue()
    {
        return optional(MODIFY);
    }

    public Modify getModify()
    {
        return new Modify(getModifyValue());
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
        return "D-CALL RESTORE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" TRANSMISSION GRANT:").append(getTransmissionGrant());

        if(isTransmissionRequestNotPermitted())
        {
            sb.append(" TRANSMISSION REQUEST NOT PERMITTED");
        }

        if(isResetCallTimeout())
        {
            sb.append(" RESET CALL TIMEOUT");
        }

        if(hasNewCallIdentifier())
        {
            sb.append(" NEW CALL IDENTIFIER:").append(getNewCallIdentifierValue());
        }

        if(hasCallTimeout())
        {
            sb.append(" CALL TIMEOUT:").append(getCallTimeout());
        }

        if(hasCallStatus())
        {
            sb.append(" CALL STATUS:").append(getCallStatus());
        }

        if(hasModify())
        {
            sb.append(" ").append(getModify());
        }

        if(hasNotificationIndicator())
        {
            sb.append(" NOTIFICATION INDICATOR:").append(getNotificationIndicatorValue());
        }

        describeElements(sb);
    }
}
