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
    private static final IntField SITE_PROTOCOL = IntField.length8(64);
    private static final FragmentedIntField LATITUDE = littleEndian32(72);
    private static final FragmentedIntField LONGITUDE = littleEndian32(104);
    private static final IntField POWER_PRODUCT = IntField.length8(136);
    private static final IntField MAXIMUM_TRANSMIT_POWER = IntField.length8(144);
    //Four for each channel
    private static final IntField TIMESLOT_COUNT = IntField.length8(152);
    private static final IntField CHANNEL_COUNT = IntField.length8(160);

    //Channel records.  The flags and network ID follow a descriptor, and its length depends on the type.
    private static final int RECORDS_OCTET = 21;
    private static final int MINIMUM_RECORD_OCTETS = 2;
    private static final int RECORD_FIXED_OCTETS = 4;
    private static final IntField RECORD_INDEX = IntField.length8(0);
    private static final IntField RECORD_TYPE = IntField.length8(8);
    private static final FragmentedIntField RECORD_NUMBER = littleEndian16(16);
    private static final FragmentedIntField RECORD_SECOND_CHANNEL = littleEndian16(32);
    private static final int TYPE_FORMAT_MASK = 7;
    private static final int TYPE_FORMAT_SECOND_CHANNEL = 2;
    //Relative to the end of the descriptor
    private static final IntField RECORD_FLAGS = IntField.length8(8);
    private static final FragmentedIntField RECORD_NETWORK_ID = littleEndian16(16);
    private static final int FLAG_DATA_LINK = 0x02;

    protected SiteInformation(CorrectedBinaryMessage message)
    {
        super(message);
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
            if(start + MINIMUM_RECORD_OCTETS > length)
            {
                return false;
            }
            start += RECORD_FIXED_OCTETS + ChannelPlan.descriptorLength(message.getInt(RECORD_TYPE, 8 * start));
        }
        return start == length;
    }

    /**
     * Channel of a site
     * @param index at the site, from 1
     * @param type of the record, with the band
     * @param number of the channel
     * @param secondChannel number, or -1 when absent.  An explicitly transmitted zero is preserved.
     * @param flags that have always been 3 for the site's own channels, and zero for the channels of neighbor sites
     * @param networkId is the service provider network ID (SPNI)
     */
    public record ChannelRecord(int index, int type, int number, int secondChannel, int flags, int networkId)
    {
        /**
         * Indicates that the channel has its data link, which is an inferred name for the flag.  It doesn't apply to a
         * neighbor site, and the observed sites have always set it for their own channels.
         */
        public boolean hasDataLink()
        {
            return (flags & FLAG_DATA_LINK) == FLAG_DATA_LINK;
        }

        public int band()
        {
            return ChannelPlan.getBand(type);
        }
    }

    public List<ChannelRecord> getChannelRecords()
    {
        List<ChannelRecord> records = new ArrayList<>();
        int offset = 8 * RECORDS_OCTET;

        for(int x = 0; x < getMessage().getInt(CHANNEL_COUNT); x++)
        {
            int type = getMessage().getInt(RECORD_TYPE, offset);
            int descriptor = 8 * ChannelPlan.descriptorLength(type);
            boolean second = (type & TYPE_FORMAT_MASK) == TYPE_FORMAT_SECOND_CHANNEL;
            records.add(new ChannelRecord(getMessage().getInt(RECORD_INDEX, offset), type,
                getMessage().getInt(RECORD_NUMBER, offset),
                second ? getMessage().getInt(RECORD_SECOND_CHANNEL, offset) : -1,
                getMessage().getInt(RECORD_FLAGS, offset + descriptor),
                getMessage().getInt(RECORD_NETWORK_ID, offset + descriptor)));
            offset += 8 * RECORD_FIXED_OCTETS + descriptor;
        }

        return records;
    }

    /** Protocol value preceding the coordinates. */
    public int getSiteProtocol()
    {
        return getMessage().getInt(SITE_PROTOCOL);
    }

    /**
     * Power product in dB, which a radio uses to set its transmit power: the weaker it receives the site, the more
     * power it needs.  The transmit power in dBW is the power product minus the received signal level in dBm.  It has
     * been -92 on all of the observed sites, so a radio that receives -105 dBm needs 13 dBW, or 43 dBm.
     */
    public int getPowerProduct()
    {
        return (byte)getMessage().getInt(POWER_PRODUCT);
    }

    /**
     * Largest transmit power for a radio at the site, in dBm.  It has been 43 dBm (20 watts) on all of the observed
     * sites.
     */
    public int getMaximumTransmitPower()
    {
        return getMessage().getInt(MAXIMUM_TRANSMIT_POWER);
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
        return getChannelRecords().stream().map(ChannelRecord::number).toList();
    }

    /**
     * Channel numbers, as above, with their frequencies when those are known
     */
    public List<String> getFormattedChannels()
    {
        return getChannelRecords().stream().map(record -> ChannelPlan.format(record.band(), record.number())).toList();
    }

    /**
     * Index at the site, from 1, of each of the channels in getChannels()
     */
    public List<Integer> getChannelIndexes()
    {
        return getChannelRecords().stream().map(ChannelRecord::index).toList();
    }

    /**
     * Service provider network ID (SPNI) of the first channel, or zero without a channel.  A radio only uses the sites
     * that have an ID that it's programmed for.  The value is 214 on DART, which is also the region in every unit ID,
     * but it's 17 on Centerpoint Energy, where the unit IDs have region 713.
     */
    public int getServiceProviderNetworkId()
    {
        List<ChannelRecord> records = getChannelRecords();
        return records.isEmpty() ? 0 : records.getFirst().networkId();
    }

    /**
     * Description of the fields
     */
    protected String describe(String label)
    {
        return label + " " + getSite() + " " + getSiteName() + " SPNI " + getServiceProviderNetworkId() +
            " CHANNELS " + getFormattedChannels() + (getLocation().isEmpty() ? "" : " LOCATION " + getLocation());
    }
}
