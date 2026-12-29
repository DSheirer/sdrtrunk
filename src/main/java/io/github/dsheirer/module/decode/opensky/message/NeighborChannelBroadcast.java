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
import java.util.List;

/**
 * Channels of one of the neighbor sites, with their names.  It starts with the identifiers of all of the neighbor sites, and
 * the last of them is the site that the rest of the message describes.
 */
public class NeighborChannelBroadcast extends ChannelInformation
{
    static final int OPCODE = 0x16;
    private static final IntField NEIGHBOR_COUNT = IntField.length8(16);
    private static final int NEIGHBORS_OCTET = 3;
    private static final int NEIGHBOR_OCTETS = 2;
    //Fields after the neighbors
    private static final FragmentedIntField LATITUDE = littleEndian32(8);
    private static final FragmentedIntField LONGITUDE = littleEndian32(40);
    private static final IntField CHANNEL_COUNT = IntField.length8(96);
    private static final int RECORDS_OCTET = 13;
    private static final FragmentedIntField SITE = littleEndian16(0);

    NeighborChannelBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        if(getOctets(message) <= NEIGHBORS_OCTET || message.getInt(NEIGHBOR_COUNT) == 0)
        {
            return false;
        }

        int details = getDetailsOctet(message);
        return getOctets(message) >= details + RECORDS_OCTET &&
            getOctets(message) == details + RECORDS_OCTET + RECORD_OCTETS * message.getInt(CHANNEL_COUNT, 8 * details);
    }

    /** Octet that follows the neighbors */
    private static int getDetailsOctet(CorrectedBinaryMessage message)
    {
        return NEIGHBORS_OCTET + NEIGHBOR_OCTETS * message.getInt(NEIGHBOR_COUNT);
    }

    @Override
    public int getSite()
    {
        return getMessage().getInt(SITE, 8 * (getDetailsOctet(getMessage()) - NEIGHBOR_OCTETS));
    }

    @Override
    public GeoPosition getPosition()
    {
        return getPosition(LATITUDE, LONGITUDE, 8 * getDetailsOctet(getMessage()));
    }

    @Override
    public List<Channel> getChannels()
    {
        int details = getDetailsOctet(getMessage());
        return getChannels(details + RECORDS_OCTET, getMessage().getInt(CHANNEL_COUNT, 8 * details));
    }

    @Override
    public String toString()
    {
        return describe("NEIGHBOR");
    }
}
