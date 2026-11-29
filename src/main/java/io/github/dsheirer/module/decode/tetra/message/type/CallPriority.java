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
 * CallPriority information element values
 */
public enum CallPriority
{
    NOT_DEFINED(0, "NOT DEFINED"),
    PRIORITY_1(1, "PRIORITY 1"),
    PRIORITY_2(2, "PRIORITY 2"),
    PRIORITY_3(3, "PRIORITY 3"),
    PRIORITY_4(4, "PRIORITY 4"),
    PRIORITY_5(5, "PRIORITY 5"),
    PRIORITY_6(6, "PRIORITY 6"),
    PRIORITY_7(7, "PRIORITY 7"),
    PRIORITY_8(8, "PRIORITY 8"),
    PRIORITY_9(9, "PRIORITY 9"),
    PRIORITY_10(10, "PRIORITY 10"),
    PRIORITY_11(11, "PRIORITY 11"),
    PREEMPTIVE_1(12, "PREEMPTIVE 1"),
    PREEMPTIVE_2(13, "PREEMPTIVE 2"),
    PREEMPTIVE_3(14, "PREEMPTIVE 3"),
    EMERGENCY(15, "EMERGENCY"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    CallPriority(int value, String label)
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
    public static CallPriority fromValue(int value)
    {
        for(CallPriority entry: values())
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
