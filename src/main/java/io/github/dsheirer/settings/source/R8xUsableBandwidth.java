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

package io.github.dsheirer.settings.source;

/**
 * Share of the sample rate used for channels on RTL-2832 tuners with an R820T or R828D tuner chip.
 */
public enum R8xUsableBandwidth
{
    /**
     * Nearly the full sample rate.  Channels in the outer part of the band decode with less margin.
     */
    WIDE(0.98, "98%"),

    /**
     * Stays clear of the IF and decimation filter roll-off at the band edges.
     */
    CLEAN(0.85, "85%");

    private final double mPercent;
    private final String mLabel;

    R8xUsableBandwidth(double percent, String label)
    {
        mPercent = percent;
        mLabel = label;
    }

    /**
     * Usable share of the sample rate, 0.0 to 1.0
     */
    public double getPercent()
    {
        return mPercent;
    }

    /**
     * Usable bandwidth for the stored name, or the default when the name isn't recognized.
     */
    public static R8xUsableBandwidth fromName(String name, R8xUsableBandwidth defaultValue)
    {
        for(R8xUsableBandwidth value: values())
        {
            if(value.name().equalsIgnoreCase(name))
            {
                return value;
            }
        }

        return defaultValue;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
