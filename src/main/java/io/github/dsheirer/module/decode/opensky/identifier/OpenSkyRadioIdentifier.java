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
package io.github.dsheirer.module.decode.opensky.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * OpenSky radio identifier, from the ten digit unit ID, eg 214-200-0376.
 *
 * The first three digits are the region, which is the same for every unit observed on a system.  The radio value is the
 * remaining seven digits: the agency (200) and the unit (0376).  Both are needed, since a system has several agencies.
 * The field names follow the usual region-agency-unit description of the ID and aren't confirmed.  Aliases match the
 * radio value, eg 2000376.
 */
public class OpenSkyRadioIdentifier extends RadioIdentifier
{
    private static final int UNITS = 10000;
    private final int mRegion;

    /**
     * Constructs an instance
     * @param region 0 to 999
     * @param radio agency and unit, 0 to 9,999,999
     * @param role of the radio
     */
    public OpenSkyRadioIdentifier(int region, int radio, Role role)
    {
        super(radio, role);
        mRegion = region;
    }

    /**
     * Creates a calling radio
     * @param unitId ten digits
     * @return identifier
     */
    public static OpenSkyRadioIdentifier createFrom(String unitId)
    {
        return new OpenSkyRadioIdentifier(Integer.parseInt(unitId.substring(0, 3)),
            Integer.parseInt(unitId.substring(3)), Role.FROM);
    }

    public int getRegion()
    {
        return mRegion;
    }

    public int getAgency()
    {
        return getValue() / UNITS;
    }

    public int getUnit()
    {
        return getValue() % UNITS;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.OPENSKY;
    }

    /** Radios with the same value in different regions are different radios. */
    @Override
    public boolean equals(Object o)
    {
        return super.equals(o) && (!(o instanceof OpenSkyRadioIdentifier radio) || radio.mRegion == mRegion);
    }

    @Override
    public int hashCode()
    {
        return super.hashCode();
    }

    @Override
    public String toString()
    {
        return String.format("%03d-%03d-%04d", mRegion, getAgency(), getUnit());
    }
}
