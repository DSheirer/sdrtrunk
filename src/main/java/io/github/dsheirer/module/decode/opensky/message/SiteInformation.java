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
    //Four for each channel
    private static final IntField TIMESLOT_COUNT = IntField.length8(152);
    private static final IntField CHANNEL_COUNT = IntField.length8(160);

    //Channel records
    private static final int RECORDS_OCTET = 21;
    private final List<ChannelRecord> mRecords;

    protected SiteInformation(CorrectedBinaryMessage message)
    {
        super(message);
        List<ChannelRecord> records = new ArrayList<>();
        int start = RECORDS_OCTET;
        for(int x = 0; x < message.getInt(CHANNEL_COUNT); x++)
        {
            int type = getOctet(message, start + 1);
            int tail = start + 1 + ChannelPlan.descriptorLength(type);
            boolean second = (type & 7) == 2;
            records.add(new ChannelRecord(getOctet(message, start), type, word(message, start + 2),
                second ? word(message, start + 4) : -1, getOctet(message, tail), word(message, tail + 1)));
            start = tail + 3;
        }
        mRecords = List.copyOf(records);
    }

    private static int word(CorrectedBinaryMessage message, int offset)
    {
        return getOctet(message, offset) | (getOctet(message, offset + 1) << 8);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int length = getOctets(message);
        if(length < RECORDS_OCTET)
        {
            return false;
        }

        int start = RECORDS_OCTET;
        for(int x = 0; x < message.getInt(CHANNEL_COUNT); x++)
        {
            if(start + 2 > length)
            {
                return false;
            }
            start += 4 + ChannelPlan.descriptorLength(getOctet(message, start + 1));
        }
        return start == length;
    }

    /** The second channel is -1 when absent. An explicitly transmitted zero is preserved. */
    public record ChannelRecord(int index, int type, int number, int secondChannel, int attribute, int region)
    {
        public int band()
        {
            return ChannelPlan.getBand(type);
        }
    }

    public List<ChannelRecord> getChannelRecords()
    {
        return mRecords;
    }

    /** Protocol value preceding the coordinates. */
    public int getSiteProtocol()
    {
        return getOctet(getMessage(), 8);
    }

    /** Signed octet following the coordinates. Its units are unknown. */
    public int getSignedOctet17()
    {
        return (byte)getOctet(getMessage(), 17);
    }

    /** Raw site header octets 8, 17 and 18 in transmission order. */
    public String getRawHeaderFields()
    {
        return String.format("%02X%02X%02X", getOctet(getMessage(), 8), getOctet(getMessage(), 17),
            getOctet(getMessage(), 18));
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
        return mRecords.stream().map(ChannelRecord::number).toList();
    }

    /**
     * Channel numbers, as above, with their frequencies when those are known
     */
    public List<String> getFormattedChannels()
    {
        return mRecords.stream().map(record -> ChannelPlan.format(record.band(), record.number())).toList();
    }

    /**
     * Index at the site, from 1, of each of the channels in getChannels()
     */
    public List<Integer> getChannelIndexes()
    {
        return mRecords.stream().map(ChannelRecord::index).toList();
    }

    /**
     * Region of the first channel, or zero without a channel.  The value is 214 on DART, which is also the region in every
     * unit ID, but it's 17 on Centerpoint Energy, where the unit IDs have region 713.
     */
    public int getRegion()
    {
        return mRecords.isEmpty() ? 0 : mRecords.getFirst().region();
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
