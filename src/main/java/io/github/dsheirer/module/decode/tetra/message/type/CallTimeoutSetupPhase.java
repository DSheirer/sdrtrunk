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
 * CallTimeoutSetupPhase information element values
 */
public enum CallTimeoutSetupPhase
{
    PREDEFINED(0, "PREDEFINED"),
    V1_S(1, "1 s"),
    V2_S(2, "2 s"),
    V5_S(3, "5 s"),
    V10_S(4, "10 s"),
    V20_S(5, "20 s"),
    V30_S(6, "30 s"),
    V60_S(7, "60 s"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    CallTimeoutSetupPhase(int value, String label)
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
    public static CallTimeoutSetupPhase fromValue(int value)
    {
        for(CallTimeoutSetupPhase entry: values())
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
