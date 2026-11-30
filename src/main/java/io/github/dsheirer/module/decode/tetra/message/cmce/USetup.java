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
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.AreaSelection;
import io.github.dsheirer.module.decode.tetra.message.type.BasicServiceInformation;
import io.github.dsheirer.module.decode.tetra.message.type.CallPriority;
import io.github.dsheirer.module.decode.tetra.message.type.ClirControl;
import io.github.dsheirer.module.decode.tetra.message.type.PartyTypeIdentifier;
import java.util.List;

/**
 * Uplink CMCE U-SETUP: call set-up request
 */
public class USetup extends CmceMessage
{
    private static final IntField AREA_SELECTION = IntField.range(5, 8);
    private static final int HOOK_SIGNALLING = 9;
    private static final int DUPLEX = 10;
    private static final IntField BASIC_SERVICE_INFORMATION = IntField.range(11, 18);
    private static final int REQUEST_OTHER_PARTY_TRANSMITS = 19;
    private static final IntField CALL_PRIORITY = IntField.range(20, 23);
    private static final IntField CLIR_CONTROL = IntField.range(24, 25);
    private static final IntField CALLED_PARTY_TYPE_IDENTIFIER = IntField.range(26, 27);
    private static final IntField CALLED_PARTY_SHORT_NUMBER = IntField.range(0, 7);
    private static final IntField CALLED_PARTY_SSI = IntField.range(0, 23);
    private static final IntField CALLED_PARTY_EXTENSION = IntField.range(0, 23);
    private int mCalledPartyShortNumberOffset = -1;
    private int mCalledPartySsiOffset = -1;
    private int mCalledPartyExtensionOffset = -1;
    private int mOptionalStart;

    public USetup(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 28;

        if(getCalledPartyTypeIdentifierValue() == 0)
        {
            mCalledPartyShortNumberOffset = pointer;
            pointer += 8;
        }

        if(getCalledPartyTypeIdentifierValue() == 1 || getCalledPartyTypeIdentifierValue() == 2)
        {
            mCalledPartySsiOffset = pointer;
            pointer += 24;
        }

        if(getCalledPartyTypeIdentifierValue() == 2)
        {
            mCalledPartyExtensionOffset = pointer;
            pointer += 24;
        }

        mOptionalStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mOptionalStart;
    }

    public int getAreaSelectionValue()
    {
        return getInt(AREA_SELECTION);
    }

    public AreaSelection getAreaSelection()
    {
        return AreaSelection.fromValue(getAreaSelectionValue());
    }

    public boolean isHookSignalling()
    {
        return getMessage().get(HOOK_SIGNALLING);
    }

    public boolean isDuplex()
    {
        return getMessage().get(DUPLEX);
    }

    public int getBasicServiceInformationValue()
    {
        return getInt(BASIC_SERVICE_INFORMATION);
    }

    public BasicServiceInformation getBasicServiceInformation()
    {
        return new BasicServiceInformation(getBasicServiceInformationValue());
    }

    public boolean isRequestOtherPartyTransmits()
    {
        return getMessage().get(REQUEST_OTHER_PARTY_TRANSMITS);
    }

    public int getCallPriorityValue()
    {
        return getInt(CALL_PRIORITY);
    }

    public CallPriority getCallPriority()
    {
        return CallPriority.fromValue(getCallPriorityValue());
    }

    public int getClirControlValue()
    {
        return getInt(CLIR_CONTROL);
    }

    public ClirControl getClirControl()
    {
        return ClirControl.fromValue(getClirControlValue());
    }

    public int getCalledPartyTypeIdentifierValue()
    {
        return getInt(CALLED_PARTY_TYPE_IDENTIFIER);
    }

    public PartyTypeIdentifier getCalledPartyTypeIdentifier()
    {
        return PartyTypeIdentifier.fromValue(getCalledPartyTypeIdentifierValue());
    }

    public int getCalledPartyShortNumberValue()
    {
        return mCalledPartyShortNumberOffset >= 0 ?
            getInt(CALLED_PARTY_SHORT_NUMBER, mCalledPartyShortNumberOffset) : -1;
    }

    public boolean hasCalledPartyShortNumber()
    {
        return mCalledPartyShortNumberOffset >= 0;
    }

    public int getCalledPartySsiValue()
    {
        return mCalledPartySsiOffset >= 0 ? getInt(CALLED_PARTY_SSI, mCalledPartySsiOffset) : -1;
    }

    public boolean hasCalledPartySsi()
    {
        return mCalledPartySsiOffset >= 0;
    }

    public int getCalledPartyExtensionValue()
    {
        return mCalledPartyExtensionOffset >= 0 ? getInt(CALLED_PARTY_EXTENSION, mCalledPartyExtensionOffset) : -1;
    }

    public boolean hasCalledPartyExtension()
    {
        return mCalledPartyExtensionOffset >= 0;
    }

    @Override
    public boolean hasCallIdentifierField()
    {
        return false;
    }

    @Override
    public String getPduName()
    {
        return "U-SETUP";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasCalledPartySsi())
        {
            identifiers.add(new TetraRadioIdentifier(getCalledPartySsiValue(),
                hasCalledPartyExtension() ? getCalledPartyExtensionValue() >> 14 : 0,
                hasCalledPartyExtension() ? getCalledPartyExtensionValue() & 0x3FFF : 0, Role.TO));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" AREA SELECTION:").append(getAreaSelection());

        if(isHookSignalling())
        {
            sb.append(" HOOK SIGNALLING");
        }

        if(isDuplex())
        {
            sb.append(" DUPLEX");
        }

        sb.append(" ").append(getBasicServiceInformation());

        if(isRequestOtherPartyTransmits())
        {
            sb.append(" REQUEST OTHER PARTY TRANSMITS");
        }

        sb.append(" CALL PRIORITY:").append(getCallPriority());
        sb.append(" CLIR CONTROL:").append(getClirControl());
        sb.append(" CALLED PARTY TYPE IDENTIFIER:").append(getCalledPartyTypeIdentifier());

        if(hasCalledPartyShortNumber())
        {
            sb.append(" CALLED PARTY SHORT NUMBER:").append(getCalledPartyShortNumberValue());
        }

        if(hasCalledPartySsi())
        {
            sb.append(" CALLED PARTY SSI:").append(getCalledPartySsiValue());
        }

        if(hasCalledPartyExtension())
        {
            sb.append(" CALLED PARTY EXTENSION:").append(getCalledPartyExtensionValue() >> 14).append('.')
                .append(getCalledPartyExtensionValue() & 0x3FFF);
        }

        describeElements(sb);
    }
}
