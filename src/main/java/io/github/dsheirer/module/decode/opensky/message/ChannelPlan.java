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

import java.util.Locale;

/**
 * Converts channel numbers to frequencies.  A channel number belongs to one of the radio's RF bands, and band 8 is the
 * rebanded 800 MHz band with the FCC's channel numbers 1 to 830.  The other bands' channels aren't converted, since they
 * haven't been observed.
 *
 * Channels from 231 are verified with recordings of 14 channels.  Lower channels follow the FCC's plan and haven't been
 * observed.
 */
public final class ChannelPlan
{
    /** Band 8: 800 MHz rebanded */
    static final int BAND_800_REBANDED = 8;
    /** Value of the octet before the channel number in the site and callsign broadcasts, which has always been this */
    static final int SITE_CHANNEL_TYPE_800_REBANDED = 0x42;
    private static final int CHANNEL_MAXIMUM = 830;
    private static final int CHANNEL_FIRST_25_KHZ = 231;
    private static final long FREQUENCY_FIRST_25_KHZ = 854_012_500;
    private static final long FREQUENCY_FIRST = 851_012_500;
    private static final int STEP = 12_500;
    /** Mutual aid channels, which have 25 kHz to the channels on both sides instead of 12.5 kHz */
    private static final int[] MUTUAL_AID_CHANNELS = {1, 39, 77, 115, 153};

    private ChannelPlan()
    {
    }

    /**
     * Frequency that the site transmits on
     * @param band number
     * @param channel number
     * @return frequency in Hertz, or zero if it isn't known
     */
    public static long getFrequency(int band, int channel)
    {
        if(band != BAND_800_REBANDED || channel < 1 || channel > CHANNEL_MAXIMUM)
        {
            return 0;
        }

        if(channel >= CHANNEL_FIRST_25_KHZ)
        {
            return FREQUENCY_FIRST_25_KHZ + 2L * STEP * (channel - CHANNEL_FIRST_25_KHZ);
        }

        int steps = channel - 1;

        for(int mutualAid : MUTUAL_AID_CHANNELS)
        {
            //Extra step before the mutual aid channel, except for the first channel, and after it
            steps += channel >= mutualAid && mutualAid > 1 ? 1 : 0;
            steps += channel > mutualAid ? 1 : 0;
        }

        return FREQUENCY_FIRST + (long)STEP * steps;
    }

    /**
     * Band for the octet before the channel number in the site and callsign broadcasts, or -1 if it isn't known
     */
    static int getBand(int siteChannelType)
    {
        return siteChannelType == SITE_CHANNEL_TYPE_800_REBANDED ? BAND_800_REBANDED : -1;
    }

    /**
     * Formats a channel number with its frequency when that's known, e.g. "364 (857.3375 MHz)"
     */
    public static String format(int band, int channel)
    {
        long frequency = getFrequency(band, channel);
        return frequency == 0 ? String.valueOf(channel) :
            String.format(Locale.US, "%d (%.4f MHz)", channel, frequency / 1E6);
    }
}
