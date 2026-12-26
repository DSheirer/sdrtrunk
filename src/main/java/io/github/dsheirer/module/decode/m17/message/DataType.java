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

package io.github.dsheirer.module.decode.m17.message;

/**
 * Content of a stream transmission
 */
public enum DataType
{
    RESERVED("RESERVED"),
    DATA("DATA"),
    VOICE("VOICE"),
    VOICE_DATA("VOICE+DATA");

    private static final DataType[] VALUES = values();
    private final String mLabel;

    DataType(String label)
    {
        mLabel = label;
    }

    /**
     * Data type for the 2-bit field value
     */
    public static DataType fromValue(int value)
    {
        return VALUES[value & 3];
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
