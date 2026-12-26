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
 * EnergySavingMode information element values
 */
public enum EnergySavingMode
{
    STAY_ALIVE(0, "STAY ALIVE"),
    ECONOMY_1(1, "ECONOMY 1"),
    ECONOMY_2(2, "ECONOMY 2"),
    ECONOMY_3(3, "ECONOMY 3"),
    ECONOMY_4(4, "ECONOMY 4"),
    ECONOMY_5(5, "ECONOMY 5"),
    ECONOMY_6(6, "ECONOMY 6"),
    ECONOMY_7(7, "ECONOMY 7"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    EnergySavingMode(int value, String label)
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
    public static EnergySavingMode fromValue(int value)
    {
        for(EnergySavingMode entry: values())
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
