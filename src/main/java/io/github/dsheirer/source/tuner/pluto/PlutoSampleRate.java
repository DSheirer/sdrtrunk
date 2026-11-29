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

package io.github.dsheirer.source.tuner.pluto;

import java.util.ArrayList;
import java.util.List;

/**
 * PlutoSDR sample rates offered to the user.  The AD9363 supports any rate in its range, so these are rates that divide
 * evenly into polyphase channelizer channels and that the Pluto's USB 2.0 connection can carry.  Each complex sample
 * uses 4 bytes on the USB link (16-bit I and Q), so rates above about 6 MHz depend on the computer and USB controller.
 */
public enum PlutoSampleRate
{
    RATE_2_5(2_500_000, "2.50 MHz"),
    RATE_3_0(3_000_000, "3.00 MHz"),
    RATE_4_0(4_000_000, "4.00 MHz"),
    RATE_5_0(5_000_000, "5.00 MHz"),
    RATE_6_0(6_000_000, "6.00 MHz"),
    RATE_7_5(7_500_000, "7.50 MHz"),
    RATE_8_0(8_000_000, "8.00 MHz"),
    RATE_10_0(10_000_000, "10.00 MHz");

    public static final PlutoSampleRate DEFAULT = RATE_5_0;
    private final int mRate;
    private final String mLabel;

    PlutoSampleRate(int rate, String label)
    {
        mRate = rate;
        mLabel = label;
    }

    /**
     * Sample rate in Hertz
     */
    public int getRate()
    {
        return mRate;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Sample rates within the device range.
     * @param minimumRate in Hertz
     * @param maximumRate in Hertz
     * @return rates, lowest to highest
     */
    public static List<PlutoSampleRate> getRates(long minimumRate, long maximumRate)
    {
        List<PlutoSampleRate> rates = new ArrayList<>();

        for(PlutoSampleRate rate : values())
        {
            if(rate.getRate() >= minimumRate && rate.getRate() <= maximumRate)
            {
                rates.add(rate);
            }
        }

        return rates;
    }

    /**
     * Finds the highest rate from the list that doesn't exceed the requested rate.
     * @param rates to search, lowest to highest
     * @param requested rate in Hertz
     * @return closest rate, or the lowest rate when the requested rate is below all of them.
     */
    public static PlutoSampleRate getClosest(List<PlutoSampleRate> rates, long requested)
    {
        PlutoSampleRate closest = rates.getFirst();

        for(PlutoSampleRate rate : rates)
        {
            if(rate.getRate() <= requested)
            {
                closest = rate;
            }
        }

        return closest;
    }
}
