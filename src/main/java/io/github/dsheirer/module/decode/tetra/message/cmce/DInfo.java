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
import io.github.dsheirer.module.decode.tetra.message.type.CallStatus;
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeout;
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeoutSetupPhase;
import io.github.dsheirer.module.decode.tetra.message.type.Modify;
import java.util.List;

/**
 * Downlink CMCE D-INFO: general information about a call
 */
public class DInfo extends CmceMessage
{
    private static final int RESET_CALL_TIMEOUT = 19;
    private static final int POLL_REQUEST = 20;
    private static final IntField NEW_CALL_IDENTIFIER = IntField.range(0, 13);
    private static final IntField CALL_TIMEOUT = IntField.range(0, 3);
    private static final IntField CALL_TIMEOUT_SETUP_PHASE = IntField.range(0, 2);
    private static final IntField CALL_OWNER = IntField.range(0, 0);
    private static final IntField MODIFY = IntField.range(0, 8);
    private static final IntField CALL_STATUS = IntField.range(0, 2);
    private static final IntField TEMPORARY_ADDRESS = IntField.range(0, 23);
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField POLL_RESPONSE_PERCENTAGE = IntField.range(0, 5);
    private static final IntField POLL_RESPONSE_NUMBER = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {NEW_CALL_IDENTIFIER, CALL_TIMEOUT, CALL_TIMEOUT_SETUP_PHASE,
        CALL_OWNER, MODIFY, CALL_STATUS, TEMPORARY_ADDRESS, NOTIFICATION_INDICATOR, POLL_RESPONSE_PERCENTAGE,
        POLL_RESPONSE_NUMBER};

    public DInfo(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 21;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public boolean isResetCallTimeout()
    {
        return getMessage().get(RESET_CALL_TIMEOUT);
    }

    public boolean isPollRequest()
    {
        return getMessage().get(POLL_REQUEST);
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

    public boolean hasCallTimeoutSetupPhase()
    {
        return has(CALL_TIMEOUT_SETUP_PHASE);
    }

    public int getCallTimeoutSetupPhaseValue()
    {
        return optional(CALL_TIMEOUT_SETUP_PHASE);
    }

    public CallTimeoutSetupPhase getCallTimeoutSetupPhase()
    {
        return CallTimeoutSetupPhase.fromValue(getCallTimeoutSetupPhaseValue());
    }

    public boolean hasCallOwner()
    {
        return has(CALL_OWNER);
    }

    public boolean isCallOwner()
    {
        return has(CALL_OWNER) && getMessage().get(offset(CALL_OWNER));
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

    public boolean hasPollResponsePercentage()
    {
        return has(POLL_RESPONSE_PERCENTAGE);
    }

    public int getPollResponsePercentageValue()
    {
        return optional(POLL_RESPONSE_PERCENTAGE);
    }

    public boolean hasPollResponseNumber()
    {
        return has(POLL_RESPONSE_NUMBER);
    }

    public int getPollResponseNumberValue()
    {
        return optional(POLL_RESPONSE_NUMBER);
    }

    @Override
    public String getPduName()
    {
        return "D-INFO";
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

        if(isResetCallTimeout())
        {
            sb.append(" RESET CALL TIMEOUT");
        }

        if(isPollRequest())
        {
            sb.append(" POLL REQUEST");
        }

        if(hasNewCallIdentifier())
        {
            sb.append(" NEW CALL IDENTIFIER:").append(getNewCallIdentifierValue());
        }

        if(hasCallTimeout())
        {
            sb.append(" CALL TIMEOUT:").append(getCallTimeout());
        }

        if(hasCallTimeoutSetupPhase())
        {
            sb.append(" CALL TIMEOUT SETUP PHASE:").append(getCallTimeoutSetupPhase());
        }

        if(hasCallOwner())
        {
            sb.append(" CALL OWNER:").append(isCallOwner());
        }

        if(hasModify())
        {
            sb.append(" ").append(getModify());
        }

        if(hasCallStatus())
        {
            sb.append(" CALL STATUS:").append(getCallStatus());
        }

        if(hasTemporaryAddress())
        {
            sb.append(" TEMPORARY ADDRESS:").append(getTemporaryAddressValue());
        }

        if(hasNotificationIndicator())
        {
            sb.append(" NOTIFICATION INDICATOR:").append(getNotificationIndicatorValue());
        }

        if(hasPollResponsePercentage())
        {
            sb.append(" POLL RESPONSE PERCENTAGE:").append(getPollResponsePercentageValue());
        }

        if(hasPollResponseNumber())
        {
            sb.append(" POLL RESPONSE NUMBER:").append(getPollResponseNumberValue());
        }

        describeElements(sb);
    }
}
