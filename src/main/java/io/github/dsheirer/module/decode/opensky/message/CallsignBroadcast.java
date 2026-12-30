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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.map.GeoPosition;

/**
 * FCC callsign and location of the site.  Sites send it only every several minutes.
 */
public class CallsignBroadcast extends Broadcast
{
    private static final FragmentedIntField LATITUDE = littleEndian32(16);
    private static final FragmentedIntField LONGITUDE = littleEndian32(48);
    private static final IntField CHANNEL_TYPE = IntField.length8(80);
    private static final FragmentedIntField CHANNEL_NUMBER = littleEndian16(88);
    private static final int DESCRIPTOR = 10;

    private static int lengthOffset(CorrectedBinaryMessage message)
    {
        return DESCRIPTOR + ChannelPlan.descriptorLength(message.getInt(CHANNEL_TYPE));
    }

    CallsignBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int size = getOctets(message);
        if(size <= DESCRIPTOR)
        {
            return false;
        }
        int offset = lengthOffset(message);
        return size > offset + 1 && size == offset + 1 + getOctet(message, offset) &&
            getOctet(message, size - 1) == 0;
    }

    public String getCallsign()
    {
        int offset = lengthOffset(getMessage());
        return getMessage().parseISO8(8 * (offset + 1), getOctet(getMessage(), offset) - 1).trim();
    }

    public int getBand()
    {
        return ChannelPlan.getBand(getMessage().getInt(CHANNEL_TYPE));
    }

    /** Second channel number or -1 if absent. */
    public int getSecondChannel()
    {
        return (getMessage().getInt(CHANNEL_TYPE) & 7) == 2 ?
            getOctet(getMessage(), 13) | (getOctet(getMessage(), 14) << 8) : -1;
    }

    /**
     * Channel that sends the callsign
     */
    public int getChannel()
    {
        return getMessage().getInt(CHANNEL_NUMBER);
    }

    /**
     * Site location, or null if it isn't valid
     */
    public GeoPosition getPosition()
    {
        return getPosition(LATITUDE, LONGITUDE);
    }

    /**
     * Location text, or an empty string
     */
    public String getLocation()
    {
        return format(getPosition());
    }

    @Override
    public String toString()
    {
        return "CALLSIGN " + getCallsign() + " CHANNEL " +
            ChannelPlan.format(getBand(), getChannel()) +
            (getLocation().isEmpty() ? "" : " LOCATION " + getLocation());
    }
}
