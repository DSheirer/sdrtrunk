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
 * One of the site's other channels, with its name
 */
public class OtherChannelBroadcast extends ChannelInformation
{
    static final int OPCODE = 0x11;
    private static final FragmentedIntField SITE = littleEndian16(16);
    private static final FragmentedIntField LATITUDE = littleEndian32(40);
    private static final FragmentedIntField LONGITUDE = littleEndian32(72);
    private static final IntField CHANNEL_COUNT = IntField.length8(120);
    private static final int RECORDS_OCTET = 16;

    OtherChannelBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) >= RECORDS_OCTET &&
            getOctets(message) == RECORDS_OCTET + RECORD_OCTETS * message.getInt(CHANNEL_COUNT);
    }

    @Override
    public int getSite()
    {
        return getMessage().getInt(SITE);
    }

    @Override
    public GeoPosition getPosition()
    {
        return getPosition(LATITUDE, LONGITUDE);
    }

    @Override
    public List<Channel> getChannels()
    {
        return getChannels(RECORDS_OCTET, getMessage().getInt(CHANNEL_COUNT));
    }

    @Override
    public String toString()
    {
        return describe("OTHER CHANNEL AT SITE");
    }
}
