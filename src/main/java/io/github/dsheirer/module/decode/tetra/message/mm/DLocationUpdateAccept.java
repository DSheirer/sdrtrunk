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
import io.github.dsheirer.module.decode.tetra.message.type.EnergySavingInformation;
import io.github.dsheirer.module.decode.tetra.message.type.LocationUpdateAcceptType;
import java.util.List;

/**
 * Downlink MM D-LOCATION UPDATE ACCEPT: registration accepted
 */
public class DLocationUpdateAccept extends MmMessage
{
    private static final IntField LOCATION_UPDATE_ACCEPT_TYPE = IntField.range(4, 6);
    private static final IntField SSI = IntField.range(0, 23);
    private static final IntField ADDRESS_EXTENSION = IntField.range(0, 23);
    private static final IntField SUBSCRIBER_CLASS = IntField.range(0, 15);
    private static final IntField ENERGY_SAVING_INFORMATION = IntField.range(0, 13);
    private static final IntField SCCH_INFORMATION = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {SSI, ADDRESS_EXTENSION, SUBSCRIBER_CLASS,
        ENERGY_SAVING_INFORMATION, SCCH_INFORMATION};

    public DLocationUpdateAccept(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 7;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getLocationUpdateAcceptTypeValue()
    {
        return getInt(LOCATION_UPDATE_ACCEPT_TYPE);
    }

    public LocationUpdateAcceptType getLocationUpdateAcceptType()
    {
        return LocationUpdateAcceptType.fromValue(getLocationUpdateAcceptTypeValue());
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

    public boolean hasSubscriberClass()
    {
        return has(SUBSCRIBER_CLASS);
    }

    public int getSubscriberClassValue()
    {
        return optional(SUBSCRIBER_CLASS);
    }

    public boolean hasEnergySavingInformation()
    {
        return has(ENERGY_SAVING_INFORMATION);
    }

    public int getEnergySavingInformationValue()
    {
        return optional(ENERGY_SAVING_INFORMATION);
    }

    public EnergySavingInformation getEnergySavingInformation()
    {
        return new EnergySavingInformation(getEnergySavingInformationValue());
    }

    public boolean hasScchInformation()
    {
        return has(SCCH_INFORMATION);
    }

    public int getScchInformationValue()
    {
        return optional(SCCH_INFORMATION);
    }

    @Override
    public String getPduName()
    {
        return "D-LOCATION UPDATE ACCEPT";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);

        if(hasSsi())
        {
            identifiers.add(new TetraRadioIdentifier(getSsiValue(), 0, 0, Role.TO));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" LOCATION UPDATE ACCEPT TYPE:").append(getLocationUpdateAcceptType());

        if(hasSsi())
        {
            sb.append(" SSI:").append(getSsiValue());
        }

        if(hasAddressExtension())
        {
            sb.append(" ADDRESS EXTENSION:").append(getAddressExtensionValue() >> 14).append('.')
                .append(getAddressExtensionValue() & 0x3FFF);
        }

        if(hasSubscriberClass())
        {
            sb.append(" SUBSCRIBER CLASS:").append(getSubscriberClassValue());
        }

        if(hasEnergySavingInformation())
        {
            sb.append(" ").append(getEnergySavingInformation());
        }

        if(hasScchInformation())
        {
            sb.append(" SCCH INFORMATION:").append(getScchInformationValue());
        }

        describeElements(sb);
    }
}
