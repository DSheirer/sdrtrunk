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
 * ChannelRequestReason information element values
 */
public enum ChannelRequestReason
{
    UNSPECIFIED(0, "UNSPECIFIED"),
    CURRENT_CHANNEL_RADIO_RELINQUISHABLE(1, "CURRENT CHANNEL RADIO RELINQUISHABLE"),
    CURRENT_CHANNEL_RADIO_IMPROVABLE(2, "CURRENT CHANNEL RADIO IMPROVABLE"),
    HIGHER_LEVEL_OF_SERVICE(3, "HIGHER LEVEL OF SERVICE"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    ChannelRequestReason(int value, String label)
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
    public static ChannelRequestReason fromValue(int value)
    {
        for(ChannelRequestReason entry: values())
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
