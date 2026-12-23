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
 * How the tuner manager chooses a tuner for each channel.
 */
public enum TunerStrategy
{
    /**
     * Loads and reuses each tuner as fully as possible, retuning it when that fits more channels.
     */
    COVERAGE_OPTIMIZATION("Coverage Optimization"),

    /**
     * Avoids retuning tuners that carry a control or conventional channel by using tuners that already cover the
     * frequency or are idle, and moves idle tuners ahead of time toward the traffic frequencies in use.
     */
    DECODE_STABILITY("Decode Stability");

    private final String mLabel;

    TunerStrategy(String label)
    {
        mLabel = label;
    }

    /**
     * Strategy for the stored name, or the default when the name isn't recognized.
     */
    public static TunerStrategy fromName(String name, TunerStrategy defaultStrategy)
    {
        for(TunerStrategy strategy: values())
        {
            if(strategy.name().equalsIgnoreCase(name))
            {
                return strategy;
            }
        }

        return defaultStrategy;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
