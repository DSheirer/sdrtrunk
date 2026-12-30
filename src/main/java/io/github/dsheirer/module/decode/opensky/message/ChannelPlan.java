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

/** OpenSky forward and reverse frequencies of channel numbers */
public final class ChannelPlan
{
    private ChannelPlan()
    {
    }

    /** Site transmit frequency in Hz, or zero for an unknown band or channel. */
    public static long getFrequency(int band, int channel)
    {
        FrequencyBandPlan.Frequencies pair = FrequencyBandPlan.lookup(band, channel);
        return pair == null ? 0 : pair.forward();
    }

    /** Site receive frequency in Hz, or zero for an unknown band or channel. */
    public static long getReverseFrequency(int band, int channel)
    {
        FrequencyBandPlan.Frequencies pair = FrequencyBandPlan.lookup(band, channel);
        return pair == null ? 0 : pair.reverse();
    }

    /**
     * Band for the octet before the channel number in the site and callsign broadcasts, or -1 if it isn't known
     */
    static int getBand(int siteChannelType)
    {
        int count = siteChannelType & 7;
        return count == 1 || count == 2 ? (siteChannelType >>> 3) & 31 : -1;
    }

    /** Descriptor plus one or two little-endian channel numbers. Keep the legacy width for unknown layouts. */
    static int descriptorLength(int type)
    {
        return (type & 7) == 1 ? 3 : 5;
    }

    /**
     * Formats a channel number with its frequency when that's known, e.g. "364 (857.3375 MHz)"
     */
    public static String format(int band, int channel)
    {
        long frequency = getFrequency(band, channel);
        return frequency == 0 ? String.valueOf(channel) :
            String.format(Locale.US, frequency % 100 == 0 ? "%d (%.4f MHz)" : "%d (%.5f MHz)",
                channel, frequency / 1E6);
    }
}
