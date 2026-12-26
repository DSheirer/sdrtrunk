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
 * AD9363 receive gain control modes
 */
public enum PlutoGainMode
{
    MANUAL("manual", "Manual"),
    SLOW_ATTACK("slow_attack", "AGC - Slow Attack"),
    FAST_ATTACK("fast_attack", "AGC - Fast Attack"),
    HYBRID("hybrid", "AGC - Hybrid");

    public static final PlutoGainMode DEFAULT = SLOW_ATTACK;
    private final String mValue;
    private final String mLabel;

    PlutoGainMode(String value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    /**
     * Value of the ad9361-phy gain_control_mode attribute
     */
    public String getValue()
    {
        return mValue;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Finds the mode for a gain_control_mode attribute value.
     * @return mode, or null if the value isn't recognized
     */
    public static PlutoGainMode fromValue(String value)
    {
        for(PlutoGainMode mode : values())
        {
            if(mode.getValue().equalsIgnoreCase(value))
            {
                return mode;
            }
        }

        return null;
    }

    /**
     * Modes listed in a gain_control_mode_available attribute value, such as "manual fast_attack slow_attack hybrid".
     * @param available attribute value, or null when the device doesn't report it
     * @return modes in enum order, or all modes when none are recognized
     */
    public static List<PlutoGainMode> parseAvailable(String available)
    {
        List<PlutoGainMode> modes = new ArrayList<>();

        if(available != null)
        {
            List<String> values = List.of(available.trim().split("\\s+"));

            for(PlutoGainMode mode : values())
            {
                if(values.contains(mode.getValue()))
                {
                    modes.add(mode);
                }
            }
        }

        return modes.isEmpty() ? List.of(values()) : modes;
    }
}
