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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.EnergySavingMode;
import io.github.dsheirer.module.decode.tetra.message.type.LocationUpdateType;
import java.util.List;

/**
 * Uplink MM U-LOCATION UPDATE DEMAND: registration request
 */
public class ULocationUpdateDemand extends MmMessage
{
    private static final IntField LOCATION_UPDATE_TYPE = IntField.range(4, 6);
    private static final int REQUEST_TO_APPEND_LA = 7;
    private static final int CIPHER_CONTROL = 8;
    private static final IntField CIPHERING_PARAMETERS = IntField.range(0, 9);
    private static final IntField CLASS_OF_MS = IntField.range(0, 23);
    private static final IntField ENERGY_SAVING_MODE = IntField.range(0, 2);
    private static final IntField LA_INFORMATION = IntField.range(0, 14);
    private static final IntField SSI = IntField.range(0, 23);
    private static final IntField ADDRESS_EXTENSION = IntField.range(0, 23);
    private static final IntField[] TYPE_2_FIELDS = {CLASS_OF_MS, ENERGY_SAVING_MODE, LA_INFORMATION, SSI,
        ADDRESS_EXTENSION};
    private int mCipheringParametersOffset = -1;
    private int mOptionalStart;

    public ULocationUpdateDemand(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 9;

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

    public boolean isRequestToAppendLa()
    {
        return getMessage().get(REQUEST_TO_APPEND_LA);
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

    public boolean hasClassOfMs()
    {
        return has(CLASS_OF_MS);
    }

    public int getClassOfMsValue()
    {
        return optional(CLASS_OF_MS);
    }

    public boolean hasEnergySavingMode()
    {
        return has(ENERGY_SAVING_MODE);
    }

    public int getEnergySavingModeValue()
    {
        return optional(ENERGY_SAVING_MODE);
    }

    public EnergySavingMode getEnergySavingMode()
    {
        return EnergySavingMode.fromValue(getEnergySavingModeValue());
    }

    public boolean hasLaInformation()
    {
        return has(LA_INFORMATION);
    }

    public int getLaInformationValue()
    {
        return optional(LA_INFORMATION);
    }

    public boolean hasSsi()
    {
        return has(SSI);
    }

    public int getSsiValue()
    {
        return optional(SSI);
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
        return "U-LOCATION UPDATE DEMAND";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasSsi())
        {
            identifiers.add(new TetraRadioIdentifier(getSsiValue(), 0, 0, Role.FROM));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" LOCATION UPDATE TYPE:").append(getLocationUpdateType());

        if(isRequestToAppendLa())
        {
            sb.append(" REQUEST TO APPEND LA");
        }

        if(isCipherControl())
        {
            sb.append(" CIPHER CONTROL");
        }

        if(hasCipheringParameters())
        {
            sb.append(" CIPHERING PARAMETERS:").append(getCipheringParametersValue());
        }

        if(hasClassOfMs())
        {
            sb.append(" CLASS OF MS:").append(getClassOfMsValue());
        }

        if(hasEnergySavingMode())
        {
            sb.append(" ENERGY SAVING MODE:").append(getEnergySavingMode());
        }

        if(hasLaInformation())
        {
            sb.append(" LA INFORMATION:").append(getLaInformationValue());
        }

        if(hasSsi())
        {
            sb.append(" SSI:").append(getSsiValue());
        }

        if(hasAddressExtension())
        {
            sb.append(" ADDRESS EXTENSION:").append(getAddressExtensionValue() >> 14).append('.')
                .append(getAddressExtensionValue() & 0x3FFF);
        }

        describeElements(sb);
    }
}
