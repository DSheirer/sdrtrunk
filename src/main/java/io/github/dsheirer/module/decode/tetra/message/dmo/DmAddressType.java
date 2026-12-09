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


package io.github.dsheirer.module.decode.tetra.message.dmo;

/**
 * DMO MAC destination and source address type (EN 300 396-3 clauses 9.3.5 and 9.3.27)
 */
public enum DmAddressType
{
    TRUE_SSI("TRUE SSI"),
    PSEUDO_SSI("PSEUDO SSI"),
    NONE("NONE"),
    RESERVED("RESERVED");

    private final String mLabel;

    DmAddressType(String label)
    {
        mLabel = label;
    }

    public static DmAddressType fromValue(int value)
    {
        return values()[value & 3];
    }

    /**
     * Indicates if a 24-bit address follows the address type element
     */
    public boolean hasAddress()
    {
        return this != NONE;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
