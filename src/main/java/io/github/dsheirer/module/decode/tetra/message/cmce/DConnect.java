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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.BasicServiceInformation;
import io.github.dsheirer.module.decode.tetra.message.type.CallPriority;
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeout;
import io.github.dsheirer.module.decode.tetra.message.type.TransmissionGrant;
import java.util.List;

/**
 * Downlink CMCE D-CONNECT: the call is through connected
 */
public class DConnect extends CmceMessage
{
    private static final IntField CALL_TIMEOUT = IntField.range(19, 22);
    private static final int HOOK_SIGNALLING = 23;
    private static final int DUPLEX = 24;
    private static final IntField TRANSMISSION_GRANT = IntField.range(25, 26);
    private static final int TRANSMISSION_REQUEST_NOT_PERMITTED = 27;
    private static final int CALL_OWNER = 28;
    private static final IntField CALL_PRIORITY = IntField.range(0, 3);
    private static final IntField BASIC_SERVICE_INFORMATION = IntField.range(0, 7);
    private static final IntField TEMPORARY_ADDRESS = IntField.range(0, 23);
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {CALL_PRIORITY, BASIC_SERVICE_INFORMATION, TEMPORARY_ADDRESS,
        NOTIFICATION_INDICATOR};

    public DConnect(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 29;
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

    public boolean isHookSignalling()
    {
        return getMessage().get(HOOK_SIGNALLING);
    }

    public boolean isDuplex()
    {
        return getMessage().get(DUPLEX);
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

    public boolean isCallOwner()
    {
        return getMessage().get(CALL_OWNER);
    }

    public boolean hasCallPriority()
    {
        return has(CALL_PRIORITY);
    }

    public int getCallPriorityValue()
    {
        return optional(CALL_PRIORITY);
    }

    public CallPriority getCallPriority()
    {
        return CallPriority.fromValue(getCallPriorityValue());
    }

    public boolean hasBasicServiceInformation()
    {
        return has(BASIC_SERVICE_INFORMATION);
    }

    public int getBasicServiceInformationValue()
    {
        return optional(BASIC_SERVICE_INFORMATION);
    }

    public BasicServiceInformation getBasicServiceInformation()
    {
        return new BasicServiceInformation(getBasicServiceInformationValue());
    }

    public boolean hasTemporaryAddress()
    {
        return has(TEMPORARY_ADDRESS);
    }

    public int getTemporaryAddressValue()
    {
        return optional(TEMPORARY_ADDRESS);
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
        return "D-CONNECT";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasTemporaryAddress())
        {
            identifiers.add(new TetraTalkgroupIdentifier(getTemporaryAddressValue(), 0, 0, Role.TO));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" CALL TIMEOUT:").append(getCallTimeout());

        if(isHookSignalling())
        {
            sb.append(" HOOK SIGNALLING");
        }

        if(isDuplex())
        {
            sb.append(" DUPLEX");
        }

        sb.append(" TRANSMISSION GRANT:").append(getTransmissionGrant());

        if(isTransmissionRequestNotPermitted())
        {
            sb.append(" TRANSMISSION REQUEST NOT PERMITTED");
        }

        if(isCallOwner())
        {
            sb.append(" CALL OWNER");
        }

        if(hasCallPriority())
        {
            sb.append(" CALL PRIORITY:").append(getCallPriority());
        }

        if(hasBasicServiceInformation())
        {
            sb.append(" ").append(getBasicServiceInformation());
        }

        if(hasTemporaryAddress())
        {
            sb.append(" TEMPORARY ADDRESS:").append(getTemporaryAddressValue());
        }

        if(hasNotificationIndicator())
        {
            sb.append(" NOTIFICATION INDICATOR:").append(getNotificationIndicatorValue());
        }

        describeElements(sb);
    }
}
