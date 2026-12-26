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
 * ChannelCommandValid information element values
 */
public enum ChannelCommandValid
{
    FOLLOW_MAC_CHANNEL_CHANGE(0, "FOLLOW MAC CHANNEL CHANGE"),
    CHANGE_CHANNEL_IMMEDIATELY(1, "CHANGE CHANNEL IMMEDIATELY"),
    NO_CHANNEL_CHANGE(2, "NO CHANNEL CHANGE"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    ChannelCommandValid(int value, String label)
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
    public static ChannelCommandValid fromValue(int value)
    {
        for(ChannelCommandValid entry: values())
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
