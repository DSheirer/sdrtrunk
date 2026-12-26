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
 * CallTimeout information element values
 */
public enum CallTimeout
{
    INFINITE(0, "INFINITE"),
    V30_S(1, "30 s"),
    V45_S(2, "45 s"),
    V60_S(3, "60 s"),
    V2_MIN(4, "2 min"),
    V3_MIN(5, "3 min"),
    V4_MIN(6, "4 min"),
    V5_MIN(7, "5 min"),
    V6_MIN(8, "6 min"),
    V8_MIN(9, "8 min"),
    V10_MIN(10, "10 min"),
    V12_MIN(11, "12 min"),
    V15_MIN(12, "15 min"),
    V20_MIN(13, "20 min"),
    V30_MIN(14, "30 min"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    CallTimeout(int value, String label)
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
    public static CallTimeout fromValue(int value)
    {
        for(CallTimeout entry: values())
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
