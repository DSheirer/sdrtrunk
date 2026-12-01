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
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.BasicServiceInformation;
import io.github.dsheirer.module.decode.tetra.message.type.CallPriority;
import io.github.dsheirer.module.decode.tetra.message.type.CallTimeout;
import io.github.dsheirer.module.decode.tetra.message.type.TransmissionGrant;
import java.util.List;

/**
 * Downlink CMCE D-SETUP: call set-up, sent to the called individual or group
 */
public class DSetup extends CmceMessage
{
    private static final IntField CALL_TIMEOUT = IntField.range(19, 22);
    private static final int HOOK_SIGNALLING = 23;
    private static final int DUPLEX = 24;
    private static final IntField BASIC_SERVICE_INFORMATION = IntField.range(25, 32);
    private static final IntField TRANSMISSION_GRANT = IntField.range(33, 34);
    private static final int TRANSMISSION_REQUEST_NOT_PERMITTED = 35;
    private static final IntField CALL_PRIORITY = IntField.range(36, 39);
    private static final int OPTIONAL_START = 40;

    //Type 2 elements, relative to their start
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField TEMPORARY_ADDRESS = IntField.range(0, 23);
    private static final IntField CALLING_PARTY_TYPE_IDENTIFIER = IntField.range(0, 1);
    private static final IntField[] TYPE_2_FIELDS = {NOTIFICATION_INDICATOR, TEMPORARY_ADDRESS,
        CALLING_PARTY_TYPE_IDENTIFIER};
    //Conditional elements following the calling party type identifier, relative to its start
    private static final IntField CALLING_PARTY_SSI = IntField.range(2, 25);
    private static final IntField CALLING_PARTY_MCC = IntField.range(26, 35);
    private static final IntField CALLING_PARTY_MNC = IntField.range(36, 49);

    public DSetup(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    @Override
    protected int getType2Width(int index, int offset)
    {
        if(TYPE_2_FIELDS[index] == CALLING_PARTY_TYPE_IDENTIFIER)
        {
            int type = getInt(CALLING_PARTY_TYPE_IDENTIFIER, offset);
            return 2 + (type == 1 || type == 2 ? 24 : 0) + (type == 2 ? 24 : 0);
        }

        return super.getType2Width(index, offset);
    }

    public CallTimeout getCallTimeout()
    {
        return CallTimeout.fromValue(getInt(CALL_TIMEOUT));
    }

    public boolean isHookSignalling()
    {
        return getMessage().get(HOOK_SIGNALLING);
    }

    public boolean isDuplex()
    {
        return getMessage().get(DUPLEX);
    }

    public BasicServiceInformation getBasicServiceInformation()
    {
        return new BasicServiceInformation(getInt(BASIC_SERVICE_INFORMATION));
    }

    public TransmissionGrant getTransmissionGrant()
    {
        return TransmissionGrant.fromValue(getInt(TRANSMISSION_GRANT));
    }

    public boolean isTransmissionRequestNotPermitted()
    {
        return getMessage().get(TRANSMISSION_REQUEST_NOT_PERMITTED);
    }

    public CallPriority getCallPriority()
    {
        return CallPriority.fromValue(getInt(CALL_PRIORITY));
    }

    public boolean hasTemporaryAddress()
    {
        return has(TEMPORARY_ADDRESS);
    }

    public int getTemporaryAddress()
    {
        return optional(TEMPORARY_ADDRESS);
    }

    public boolean hasCallingPartySsi()
    {
        int type = optional(CALLING_PARTY_TYPE_IDENTIFIER);
        return type == 1 || type == 2;
    }

    public int getCallingPartySsi()
    {
        return hasCallingPartySsi() ? getInt(CALLING_PARTY_SSI, offset(CALLING_PARTY_TYPE_IDENTIFIER)) : -1;
    }

    private boolean hasCallingPartyExtension()
    {
        return optional(CALLING_PARTY_TYPE_IDENTIFIER) == 2;
    }

    /**
     * Calling (transmitting) radio, or null
     */
    public TetraRadioIdentifier getCallingRadio()
    {
        if(!hasCallingPartySsi())
        {
            return null;
        }

        int mcc = 0;
        int mnc = 0;

        if(hasCallingPartyExtension())
        {
            int offset = offset(CALLING_PARTY_TYPE_IDENTIFIER);
            mcc = getInt(CALLING_PARTY_MCC, offset);
            mnc = getInt(CALLING_PARTY_MNC, offset);
        }

        return new TetraRadioIdentifier(getCallingPartySsi(), mcc, mnc, Role.FROM);
    }

    @Override
    public String getPduName()
    {
        return "D-SETUP";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        int ssi = getContext().address().ssi();

        if(ssi > 0)
        {
            identifiers.add(getBasicServiceInformation().isGroupCall() ? TetraTalkgroupIdentifier.createTo(ssi) :
                TetraRadioIdentifier.createTo(ssi));
        }

        TetraRadioIdentifier calling = getCallingRadio();

        if(calling != null)
        {
            identifiers.add(calling);
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(' ').append(getBasicServiceInformation());
        sb.append(isDuplex() ? " DUPLEX" : " SIMPLEX");
        sb.append(" PRIORITY:").append(getCallPriority());
        sb.append(" TRANSMISSION:").append(getTransmissionGrant());
        sb.append(" TIMEOUT:").append(getCallTimeout());

        if(hasCallingPartySsi())
        {
            sb.append(" FROM:").append(getCallingRadio());
        }

        if(hasTemporaryAddress())
        {
            sb.append(" TEMPORARY ADDRESS:").append(getTemporaryAddress());
        }

        describeElements(sb);
    }
}
