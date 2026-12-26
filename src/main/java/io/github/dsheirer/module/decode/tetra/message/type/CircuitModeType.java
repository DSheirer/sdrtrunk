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
 * CircuitModeType information element values
 */
public enum CircuitModeType
{
    SPEECH_TCH_S(0, "SPEECH TCH/S"),
    UNPROTECTED_DATA_TCH_7_2(1, "UNPROTECTED DATA TCH/7.2"),
    DATA_TCH_4_8_N_1(2, "DATA TCH/4.8 N=1"),
    DATA_TCH_4_8_N_4(3, "DATA TCH/4.8 N=4"),
    DATA_TCH_4_8_N_8(4, "DATA TCH/4.8 N=8"),
    DATA_TCH_2_4_N_1(5, "DATA TCH/2.4 N=1"),
    DATA_TCH_2_4_N_4(6, "DATA TCH/2.4 N=4"),
    DATA_TCH_2_4_N_8(7, "DATA TCH/2.4 N=8"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    CircuitModeType(int value, String label)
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
    public static CircuitModeType fromValue(int value)
    {
        for(CircuitModeType entry: values())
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
