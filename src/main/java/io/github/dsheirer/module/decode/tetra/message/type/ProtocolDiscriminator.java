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
 * ProtocolDiscriminator information element values
 */
public enum ProtocolDiscriminator
{
    MM(1, "MM"),
    CMCE(2, "CMCE"),
    SNDCP(4, "SNDCP"),
    MLE(5, "MLE"),
    TETRA_MANAGEMENT(6, "TETRA MANAGEMENT"),
    TEST(7, "TEST"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    ProtocolDiscriminator(int value, String label)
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
    public static ProtocolDiscriminator fromValue(int value)
    {
        for(ProtocolDiscriminator entry: values())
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
