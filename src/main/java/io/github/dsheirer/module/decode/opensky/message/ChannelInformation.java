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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Fields of the broadcasts that name a site's channels.  Observed only on Centerpoint Energy in February 2026.
 */
public abstract class ChannelInformation extends Broadcast
{
    protected static final int RECORD_OCTETS = 18;
    private static final int NAME_LENGTH = 6;
    private static final IntField NAME = IntField.length8(0);
    private static final IntField BAND = IntField.length8(56);
    private static final FragmentedIntField CHANNEL_NUMBER = littleEndian16(64);
    private static final IntField CHANNEL_INDEX = IntField.length8(80);
    private static final FragmentedIntField NETWORK_ID = littleEndian16(104);

    /**
     * Channel of a site
     * @param name of the channel, which is the site name and the index, e.g. HUMB1.  Neighbors' names are sent in
     * lower case, and converted to upper case.
     * @param band of the channel number
     * @param number of the channel
     * @param index at the site, from 1
     * @param networkId is the service provider network ID (SPNI), as in SiteInformation
     */
    public record Channel(String name, int band, int number, int index, int networkId)
    {
        @Override
        public String toString()
        {
            return name + ":" + ChannelPlan.format(band, number);
        }
    }

    protected ChannelInformation(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /** Site of the channels */
    public abstract int getSite();

    /** Channels */
    public abstract List<Channel> getChannels();

    /** Site location, or null if it isn't valid */
    public abstract GeoPosition getPosition();

    /**
     * Reads channel records
     * @param octet index of the first record
     * @param count of records
     */
    protected List<Channel> getChannels(int octet, int count)
    {
        List<Channel> channels = new ArrayList<>();

        for(int x = 0; x < count; x++)
        {
            int offset = 8 * (octet + RECORD_OCTETS * x);
            StringBuilder name = new StringBuilder();

            for(int y = 0; y < NAME_LENGTH; y++)
            {
                int character = getMessage().getInt(NAME, offset + 8 * y);

                if(character == 0)
                {
                    break;
                }

                name.append((char)character);
            }

            channels.add(new Channel(name.toString().trim().toUpperCase(Locale.ROOT), getMessage().getInt(BAND, offset),
                getMessage().getInt(CHANNEL_NUMBER, offset), getMessage().getInt(CHANNEL_INDEX, offset),
                getMessage().getInt(NETWORK_ID, offset)));
        }

        return channels;
    }

    /**
     * Description of the fields
     */
    protected String describe(String label)
    {
        String location = format(getPosition());
        return label + " " + getSite() + " CHANNELS " +
            getChannels().stream().map(Channel::toString).collect(Collectors.joining(", ", "[", "]")) +
            (location.isEmpty() ? "" : " LOCATION " + location);
    }
}
