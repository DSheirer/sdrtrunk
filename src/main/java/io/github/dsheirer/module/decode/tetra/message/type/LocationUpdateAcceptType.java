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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * LocationUpdateAcceptType information element values
 */
public enum LocationUpdateAcceptType
{
    ROAMING(0, "ROAMING"),
    TEMPORARY_REGISTRATION(1, "TEMPORARY REGISTRATION"),
    PERIODIC(2, "PERIODIC"),
    ITSI_ATTACH(3, "ITSI ATTACH"),
    SERVICE_RESTORATION_ROAMING(4, "SERVICE RESTORATION ROAMING"),
    MIGRATING(5, "MIGRATING"),
    DEMAND(6, "DEMAND"),
    DISABLED_MS(7, "DISABLED MS"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    LocationUpdateAcceptType(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    public int getValue()
    {
        return mValue;
    }

    /**
     * Entry for the transmitted value
     */
    public static LocationUpdateAcceptType fromValue(int value)
    {
        for(LocationUpdateAcceptType entry: values())
        {
            if(entry.mValue == value)
            {
                return entry;
            }
        }

        return RESERVED;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
