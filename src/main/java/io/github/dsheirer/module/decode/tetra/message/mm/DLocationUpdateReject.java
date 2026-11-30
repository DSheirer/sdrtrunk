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

package io.github.dsheirer.module.decode.tetra.message.mm;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.LocationUpdateType;
import io.github.dsheirer.module.decode.tetra.message.type.RejectCause;

/**
 * Downlink MM D-LOCATION UPDATE REJECT
 */
public class DLocationUpdateReject extends MmMessage
{
    private static final IntField LOCATION_UPDATE_TYPE = IntField.range(4, 6);
    private static final IntField REJECT_CAUSE = IntField.range(7, 11);
    private static final int CIPHER_CONTROL = 12;
    private static final IntField CIPHERING_PARAMETERS = IntField.range(0, 9);
    private static final IntField ADDRESS_EXTENSION = IntField.range(0, 23);
    private static final IntField[] TYPE_2_FIELDS = {ADDRESS_EXTENSION};
    private int mCipheringParametersOffset = -1;
    private int mOptionalStart;

    public DLocationUpdateReject(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 13;

        if(isCipherControl())
        {
            mCipheringParametersOffset = pointer;
            pointer += 10;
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

    public int getLocationUpdateTypeValue()
    {
        return getInt(LOCATION_UPDATE_TYPE);
    }

    public LocationUpdateType getLocationUpdateType()
    {
        return LocationUpdateType.fromValue(getLocationUpdateTypeValue());
    }

    public int getRejectCauseValue()
    {
        return getInt(REJECT_CAUSE);
    }

    public RejectCause getRejectCause()
    {
        return RejectCause.fromValue(getRejectCauseValue());
    }

    public boolean isCipherControl()
    {
        return getMessage().get(CIPHER_CONTROL);
    }

    public int getCipheringParametersValue()
    {
        return mCipheringParametersOffset >= 0 ? getInt(CIPHERING_PARAMETERS, mCipheringParametersOffset) : -1;
    }

    public boolean hasCipheringParameters()
    {
        return mCipheringParametersOffset >= 0;
    }

    public boolean hasAddressExtension()
    {
        return has(ADDRESS_EXTENSION);
    }

    public int getAddressExtensionValue()
    {
        return optional(ADDRESS_EXTENSION);
    }

    @Override
    public String getPduName()
    {
        return "D-LOCATION UPDATE REJECT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" LOCATION UPDATE TYPE:").append(getLocationUpdateType());
        sb.append(" REJECT CAUSE:").append(getRejectCause());

        if(isCipherControl())
        {
            sb.append(" CIPHER CONTROL");
        }

        if(hasCipheringParameters())
        {
            sb.append(" CIPHERING PARAMETERS:").append(getCipheringParametersValue());
        }

        if(hasAddressExtension())
        {
            sb.append(" ADDRESS EXTENSION:").append(getAddressExtensionValue() >> 14).append('.')
                .append(getAddressExtensionValue() & 0x3FFF);
        }

        describeElements(sb);
    }
}
