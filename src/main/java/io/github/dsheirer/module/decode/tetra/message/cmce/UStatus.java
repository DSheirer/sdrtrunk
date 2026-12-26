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
import io.github.dsheirer.module.decode.tetra.message.type.PartyTypeIdentifier;
import io.github.dsheirer.module.decode.tetra.message.type.PreCodedStatus;
import java.util.List;

/**
 * Uplink CMCE U-STATUS: a pre-coded status message
 */
public class UStatus extends CmceMessage
{
    private static final IntField AREA_SELECTION = IntField.range(5, 8);
    private static final IntField CALLED_PARTY_TYPE_IDENTIFIER = IntField.range(9, 10);
    private static final IntField CALLED_PARTY_SHORT_NUMBER = IntField.range(0, 7);
    private static final IntField CALLED_PARTY_SSI = IntField.range(0, 23);
    private static final IntField CALLED_PARTY_EXTENSION = IntField.range(0, 23);
    private static final IntField PRE_CODED_STATUS = IntField.range(0, 15);
    private int mCalledPartyShortNumberOffset = -1;
    private int mCalledPartySsiOffset = -1;
    private int mCalledPartyExtensionOffset = -1;
    private int mPreCodedStatusOffset = -1;
    private int mOptionalStart;

    public UStatus(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 11;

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

        mPreCodedStatusOffset = pointer;
        pointer += 16;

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
        return "U-STATUS";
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

        sb.append(" ").append(getPreCodedStatus());
        describeElements(sb);
    }
}
