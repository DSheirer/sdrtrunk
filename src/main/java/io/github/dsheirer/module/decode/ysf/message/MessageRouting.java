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

package io.github.dsheirer.module.decode.ysf.message;

/**
 * FICH message routing (MR): the transmission path of the message.
 */
public enum MessageRouting
{
    DIRECT("DIRECT"),
    DOWNLINK_UPLINK_IDLE("REPEATER DOWNLINK - UPLINK IDLE"),
    DOWNLINK_UPLINK_BUSY("REPEATER DOWNLINK - UPLINK BUSY"),
    RESERVED("RESERVED");

    private final String mLabel;

    MessageRouting(String label)
    {
        mLabel = label;
    }

    /**
     * Indicates if the frame is transmitted by a repeater.
     */
    public boolean isRepeater()
    {
        return this == DOWNLINK_UPLINK_IDLE || this == DOWNLINK_UPLINK_BUSY;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Lookup the message routing from the 3-bit field value.
     */
    public static MessageRouting fromValue(int value)
    {
        return switch(value)
        {
            case 0 -> DIRECT;
            case 1 -> DOWNLINK_UPLINK_IDLE;
            case 2 -> DOWNLINK_UPLINK_BUSY;
            default -> RESERVED;
        };
    }
}
