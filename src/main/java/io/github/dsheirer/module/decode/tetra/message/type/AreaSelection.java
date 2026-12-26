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
 * AreaSelection information element values
 */
public enum AreaSelection
{
    NOT_DEFINED(0, "NOT DEFINED"),
    AREA_1(1, "AREA 1"),
    AREA_2(2, "AREA 2"),
    AREA_3(3, "AREA 3"),
    AREA_4(4, "AREA 4"),
    AREA_5(5, "AREA 5"),
    AREA_6(6, "AREA 6"),
    AREA_7(7, "AREA 7"),
    AREA_8(8, "AREA 8"),
    AREA_9(9, "AREA 9"),
    AREA_10(10, "AREA 10"),
    AREA_11(11, "AREA 11"),
    AREA_12(12, "AREA 12"),
    AREA_13(13, "AREA 13"),
    AREA_14(14, "AREA 14"),
    AREA_15(15, "AREA 15"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    AreaSelection(int value, String label)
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
    public static AreaSelection fromValue(int value)
    {
        for(AreaSelection entry: values())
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
