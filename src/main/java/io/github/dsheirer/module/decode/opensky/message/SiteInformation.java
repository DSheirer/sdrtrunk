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

/**
 * Fields that a site broadcasts about itself and about each neighbor site
 */
public abstract class SiteInformation extends Broadcast
{
    private static final FragmentedIntField SITE = littleEndian16(16);
    private static final int NAME = 32;
    private static final int NAME_LENGTH = 4;
    private static final FragmentedIntField LATITUDE = littleEndian32(72);
    private static final FragmentedIntField LONGITUDE = littleEndian32(104);
    //Octets 17 and 18 are 11172 for every site of the DART and Centerpoint Energy systems.  The meaning isn't known.
    //Four for each channel
    private static final IntField TIMESLOT_COUNT = IntField.length8(152);
    private static final IntField CHANNEL_COUNT = IntField.length8(160);

    //Channel records
    private static final int RECORDS_OCTET = 21;
    private static final int RECORD_OCTETS = 9;
    private static final IntField CHANNEL_INDEX = IntField.length8(168);
    private static final IntField CHANNEL_TYPE = IntField.length8(176);
    private static final FragmentedIntField CHANNEL_NUMBER = littleEndian16(184);
    private static final FragmentedIntField REGION = littleEndian16(224);

    protected SiteInformation(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /**
     * Indicates if the message has the length for its number of channels
     */
    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) >= RECORDS_OCTET &&
            getOctets(message) == RECORDS_OCTET + RECORD_OCTETS * message.getInt(CHANNEL_COUNT);
    }

    public int getSite()
    {
        return getMessage().getInt(SITE);
    }

    /**
     * Four character site name, e.g. BOA8 or 18TH.  Neighbor broadcasts send the names in lower case, and
     * they are converted to upper case to match the site's own broadcast.
     */
    public String getSiteName()
    {
        return getMessage().parseISO8(NAME, NAME_LENGTH).trim().toUpperCase(Locale.ROOT);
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

    /**
     * Timeslots in all of the site's channels
     */
    public int getTimeslotCount()
    {
        return getMessage().getInt(TIMESLOT_COUNT);
    }

    /**
     * Channel numbers.  The site's own broadcast lists the channel that sends it first.
     */
    public List<Integer> getChannels()
    {
        List<Integer> channels = new ArrayList<>();

        for(int x = 0; x < getMessage().getInt(CHANNEL_COUNT); x++)
        {
            channels.add(getMessage().getInt(CHANNEL_NUMBER, 8 * RECORD_OCTETS * x));
        }

        return channels;
    }

    /**
     * Channel numbers, as above, with their frequencies when those are known
     */
    public List<String> getFormattedChannels()
    {
        List<String> channels = new ArrayList<>();

        for(int x = 0; x < getMessage().getInt(CHANNEL_COUNT); x++)
        {
            int offset = 8 * RECORD_OCTETS * x;
            channels.add(ChannelPlan.format(ChannelPlan.getBand(getMessage().getInt(CHANNEL_TYPE, offset)),
                getMessage().getInt(CHANNEL_NUMBER, offset)));
        }

        return channels;
    }

    /**
     * Index at the site, from 1, of each of the channels in getChannels()
     */
    public List<Integer> getChannelIndexes()
    {
        List<Integer> indexes = new ArrayList<>();

        for(int x = 0; x < getMessage().getInt(CHANNEL_COUNT); x++)
        {
            indexes.add(getMessage().getInt(CHANNEL_INDEX, 8 * RECORD_OCTETS * x));
        }

        return indexes;
    }

    /**
     * Region of the first channel, or zero without a channel.  The value is 214 on DART, which is also the region in every
     * unit ID, but it's 17 on Centerpoint Energy, where the unit IDs have region 713.
     */
    public int getRegion()
    {
        return getMessage().getInt(CHANNEL_COUNT) > 0 ? getMessage().getInt(REGION) : 0;
    }

    /**
     * Description of the fields
     */
    protected String describe(String label)
    {
        return label + " " + getSite() + " " + getSiteName() + " REGION " + getRegion() +
            " CHANNELS " + getFormattedChannels() + (getLocation().isEmpty() ? "" : " LOCATION " + getLocation());
    }
}
