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
import io.github.dsheirer.module.decode.tetra.message.type.PartyTypeIdentifier;
import io.github.dsheirer.module.decode.tetra.message.type.PreCodedStatus;
import java.util.List;

/**
 * Downlink CMCE D-STATUS: a pre-coded status message
 */
public class DStatus extends CmceMessage
{
    private static final IntField CALLING_PARTY_TYPE_IDENTIFIER = IntField.range(5, 6);
    private static final IntField CALLING_PARTY_SSI = IntField.range(0, 23);
    private static final IntField CALLING_PARTY_EXTENSION = IntField.range(0, 23);
    private static final IntField PRE_CODED_STATUS = IntField.range(0, 15);
    private int mCallingPartySsiOffset = -1;
    private int mCallingPartyExtensionOffset = -1;
    private int mPreCodedStatusOffset = -1;
    private int mOptionalStart;

    public DStatus(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 7;

        if(getCallingPartyTypeIdentifierValue() == 1 || getCallingPartyTypeIdentifierValue() == 2)
        {
            mCallingPartySsiOffset = pointer;
            pointer += 24;
        }

        if(getCallingPartyTypeIdentifierValue() == 2)
        {
            mCallingPartyExtensionOffset = pointer;
            pointer += 24;
        }

        mPreCodedStatusOffset = pointer;
        pointer += 16;

        mOptionalStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mOptionalStart;
    }

    public int getCallingPartyTypeIdentifierValue()
    {
        return getInt(CALLING_PARTY_TYPE_IDENTIFIER);
    }

    public PartyTypeIdentifier getCallingPartyTypeIdentifier()
    {
        return PartyTypeIdentifier.fromValue(getCallingPartyTypeIdentifierValue());
    }

    public int getCallingPartySsiValue()
    {
        return mCallingPartySsiOffset >= 0 ? getInt(CALLING_PARTY_SSI, mCallingPartySsiOffset) : -1;
    }

    public boolean hasCallingPartySsi()
    {
        return mCallingPartySsiOffset >= 0;
    }

    public int getCallingPartyExtensionValue()
    {
        return mCallingPartyExtensionOffset >= 0 ? getInt(CALLING_PARTY_EXTENSION, mCallingPartyExtensionOffset) : -1;
    }

    public boolean hasCallingPartyExtension()
    {
        return mCallingPartyExtensionOffset >= 0;
    }

    public int getPreCodedStatusValue()
    {
        return mPreCodedStatusOffset >= 0 ? getInt(PRE_CODED_STATUS, mPreCodedStatusOffset) : -1;
    }

    public PreCodedStatus getPreCodedStatus()
    {
        return new PreCodedStatus(getPreCodedStatusValue());
    }

    @Override
    public boolean hasCallIdentifierField()
    {
        return false;
    }

    @Override
    public String getPduName()
    {
        return "D-STATUS";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasCallingPartySsi())
        {
            identifiers.add(new TetraRadioIdentifier(getCallingPartySsiValue(),
                hasCallingPartyExtension() ? getCallingPartyExtensionValue() >> 14 : 0,
                hasCallingPartyExtension() ? getCallingPartyExtensionValue() & 0x3FFF : 0, Role.FROM));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" CALLING PARTY TYPE IDENTIFIER:").append(getCallingPartyTypeIdentifier());

        if(hasCallingPartySsi())
        {
            sb.append(" CALLING PARTY SSI:").append(getCallingPartySsiValue());
        }

        if(hasCallingPartyExtension())
        {
            sb.append(" CALLING PARTY EXTENSION:").append(getCallingPartyExtensionValue() >> 14).append('.')
                .append(getCallingPartyExtensionValue() & 0x3FFF);
        }

        sb.append(" ").append(getPreCodedStatus());
        describeElements(sb);
    }
}
