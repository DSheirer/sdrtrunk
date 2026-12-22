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

package io.github.dsheirer.module.decode.m17.message;

/**
 * Protocol of the content of a packet
 */
public enum PacketProtocol
{
    RAW(0, "RAW"),
    AX25(1, "AX.25"),
    APRS(2, "APRS"),
    SIX_LOWPAN(3, "6LoWPAN"),
    IPV4(4, "IPv4"),
    SMS(5, "SMS"),
    WINLINK(6, "WINLINK"),
    UNKNOWN(-1, "UNKNOWN");

    private final int mValue;
    private final String mLabel;

    PacketProtocol(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    /**
     * Protocol for the identifier value
     */
    public static PacketProtocol fromValue(int value)
    {
        for(PacketProtocol protocol: values())
        {
            if(protocol.mValue == value)
            {
                return protocol;
            }
        }

        return UNKNOWN;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
