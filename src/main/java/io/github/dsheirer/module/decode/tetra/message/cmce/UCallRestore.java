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
import io.github.dsheirer.module.decode.tetra.message.type.BasicServiceInformation;
import io.github.dsheirer.module.decode.tetra.message.type.PartyTypeIdentifier;
import java.util.List;

/**
 * Uplink CMCE U-CALL RESTORE
 */
public class UCallRestore extends CmceMessage
{
    private static final int REQUEST_OTHER_PARTY_TRANSMITS = 19;
    private static final IntField OTHER_PARTY_TYPE_IDENTIFIER = IntField.range(20, 21);
    private static final IntField OTHER_PARTY_SHORT_NUMBER = IntField.range(0, 7);
    private static final IntField OTHER_PARTY_SSI = IntField.range(0, 23);
    private static final IntField OTHER_PARTY_EXTENSION = IntField.range(0, 23);
    private static final IntField BASIC_SERVICE_INFORMATION = IntField.range(0, 7);
    private static final IntField[] TYPE_2_FIELDS = {BASIC_SERVICE_INFORMATION};
    private int mOtherPartyShortNumberOffset = -1;
    private int mOtherPartySsiOffset = -1;
    private int mOtherPartyExtensionOffset = -1;
    private int mOptionalStart;

    public UCallRestore(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 22;

        if(getOtherPartyTypeIdentifierValue() == 0)
        {
            mOtherPartyShortNumberOffset = pointer;
            pointer += 8;
        }

        if(getOtherPartyTypeIdentifierValue() == 1 || getOtherPartyTypeIdentifierValue() == 2)
        {
            mOtherPartySsiOffset = pointer;
            pointer += 24;
        }

        if(getOtherPartyTypeIdentifierValue() == 2)
        {
            mOtherPartyExtensionOffset = pointer;
            pointer += 24;
        }

        mOptionalStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mOptionalStart;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public boolean isRequestOtherPartyTransmits()
    {
        return getMessage().get(REQUEST_OTHER_PARTY_TRANSMITS);
    }

    public int getOtherPartyTypeIdentifierValue()
    {
        return getInt(OTHER_PARTY_TYPE_IDENTIFIER);
    }

    public PartyTypeIdentifier getOtherPartyTypeIdentifier()
    {
        return PartyTypeIdentifier.fromValue(getOtherPartyTypeIdentifierValue());
    }

    public int getOtherPartyShortNumberValue()
    {
        return mOtherPartyShortNumberOffset >= 0 ? getInt(OTHER_PARTY_SHORT_NUMBER, mOtherPartyShortNumberOffset) : -1;
    }

    public boolean hasOtherPartyShortNumber()
    {
        return mOtherPartyShortNumberOffset >= 0;
    }

    public int getOtherPartySsiValue()
    {
        return mOtherPartySsiOffset >= 0 ? getInt(OTHER_PARTY_SSI, mOtherPartySsiOffset) : -1;
    }

    public boolean hasOtherPartySsi()
    {
        return mOtherPartySsiOffset >= 0;
    }

    public int getOtherPartyExtensionValue()
    {
        return mOtherPartyExtensionOffset >= 0 ? getInt(OTHER_PARTY_EXTENSION, mOtherPartyExtensionOffset) : -1;
    }

    public boolean hasOtherPartyExtension()
    {
        return mOtherPartyExtensionOffset >= 0;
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

    @Override
    public String getPduName()
    {
        return "U-CALL RESTORE";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasOtherPartySsi())
        {
            identifiers.add(new TetraRadioIdentifier(getOtherPartySsiValue(),
                hasOtherPartyExtension() ? getOtherPartyExtensionValue() >> 14 : 0,
                hasOtherPartyExtension() ? getOtherPartyExtensionValue() & 0x3FFF : 0, Role.ANY));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isRequestOtherPartyTransmits())
        {
            sb.append(" REQUEST OTHER PARTY TRANSMITS");
        }

        sb.append(" OTHER PARTY TYPE IDENTIFIER:").append(getOtherPartyTypeIdentifier());

        if(hasOtherPartyShortNumber())
        {
            sb.append(" OTHER PARTY SHORT NUMBER:").append(getOtherPartyShortNumberValue());
        }

        if(hasOtherPartySsi())
        {
            sb.append(" OTHER PARTY SSI:").append(getOtherPartySsiValue());
        }

        if(hasOtherPartyExtension())
        {
            sb.append(" OTHER PARTY EXTENSION:").append(getOtherPartyExtensionValue() >> 14).append('.')
                .append(getOtherPartyExtensionValue() & 0x3FFF);
        }

        if(hasBasicServiceInformation())
        {
            sb.append(" ").append(getBasicServiceInformation());
        }

        describeElements(sb);
    }
}
