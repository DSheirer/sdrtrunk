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

/**
 * Fields that a site broadcasts about itself and about each neighbor site
 */
public abstract class SiteInformation extends OpenSkyBroadcast
{
    private static final FragmentedIntField SITE = littleEndian16(16);
    private static final int NAME = 32;
    private static final int NAME_LENGTH = 4;
    private static final FragmentedIntField LATITUDE = littleEndian32(72);
    private static final FragmentedIntField LONGITUDE = littleEndian32(104);
    private static final FragmentedIntField SYSTEM = littleEndian16(136);
    //Four for each channel
    private static final IntField TIMESLOT_COUNT = IntField.length8(152);
    private static final IntField CHANNEL_COUNT = IntField.length8(160);

    //Channel records
    private static final int RECORDS_OCTET = 21;
    private static final int RECORD_OCTETS = 9;
    private static final IntField CHANNEL_INDEX = IntField.length8(168);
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
     * Four character site name, e.g. BOA8 or 18TH.  Neighbor broadcasts have the names in lower case.
     */
    public String getSiteName()
    {
        return getMessage().parseISO8(NAME, NAME_LENGTH).trim();
    }

    /**
     * System identifier.  Every DART site broadcasts the same value (11172), but no other system has been observed, so
     * its meaning is inferred.
     */
    public int getSystem()
    {
        return getMessage().getInt(SYSTEM);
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
     * unit ID, so its meaning is inferred.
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
        return label + " " + getSite() + " " + getSiteName() + " SYSTEM " + getSystem() + " REGION " + getRegion() +
            " CHANNELS " + getChannels() + (getLocation().isEmpty() ? "" : " LOCATION " + getLocation());
    }
}
