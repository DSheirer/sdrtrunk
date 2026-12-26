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

package io.github.dsheirer.module.decode.dpmr.message;

/**
 * UDT format (clause 5.5.36): format of the data carried in Appended_Data messages.
 */
public enum UDTFormat
{
    BCD(2, "BCD"),
    BINARY(1, "BINARY"),
    IPV4(6, "IPV4"),
    IPV6(7, "IPV6"),
    ISO_7(3, "ISO 7-BIT TEXT"),
    ISO_8(4, "ISO 8-BIT TEXT"),
    MS_ID(0, "MS ID"),
    NMEA(5, "NMEA LOCATION");

    private static final UDTFormat[] LOOKUP = new UDTFormat[8];

    static
    {
        for(UDTFormat format : values())
        {
            LOOKUP[format.mValue] = format;
        }
    }

    private final int mValue;
    private final String mLabel;

    UDTFormat(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    /**
     * 3-bit UDT_FMT field value.
     */
    public int getValue()
    {
        return mValue;
    }

    /**
     * Lookup the format from the 3-bit field value.
     */
    public static UDTFormat fromValue(int value)
    {
        return LOOKUP[value & 0x7];
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
