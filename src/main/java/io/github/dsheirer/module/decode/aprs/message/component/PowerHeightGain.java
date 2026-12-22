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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Station power, antenna height, gain and directivity data extension: PHGphgd
 */
public class PowerHeightGain extends DataExtension
{
    private static final IntField POWER = IntField.length8(24);
    private static final IntField HEIGHT = IntField.length8(32);
    private static final IntField GAIN = IntField.length8(40);
    private static final IntField DIRECTIVITY = IntField.length8(48);

    /**
     * Constructs an instance
     */
    public PowerHeightGain(InformationField information, int start)
    {
        super(information, start);
    }

    @Override
    public boolean isValid()
    {
        return get(POWER) >= 0 && getHeightCode(getInformation(), getStart(), HEIGHT) >= 0 && get(GAIN) >= 0 &&
            isDirectivity(get(DIRECTIVITY));
    }

    private int get(IntField field)
    {
        return getInformation().getDecimal(field, getStart());
    }

    /**
     * Height code.  A height above the highest digit is sent as the ASCII characters that follow the digits.
     */
    static int getHeightCode(InformationField information, int start, IntField field)
    {
        int code = information.getInt(field, start) - '0';
        return code >= 0 && code <= 20 ? code : -1;
    }

    static boolean isDirectivity(int value)
    {
        return value >= 0 && value <= 8;
    }

    /**
     * Height in feet for the code
     */
    static int getHeight(int code)
    {
        return 10 << code;
    }

    /**
     * Description of the directivity value
     */
    static String getDirectivity(int value)
    {
        return value == 0 ? "OMNI" : value * 45 + " DEG";
    }

    /**
     * Transmitter power in watts
     */
    public int getPower()
    {
        int power = get(POWER);
        return power * power;
    }

    /**
     * Antenna height above average terrain in feet
     */
    public int getHeight()
    {
        return getHeight(getHeightCode(getInformation(), getStart(), HEIGHT));
    }

    /**
     * Antenna gain in decibels
     */
    public int getGain()
    {
        return get(GAIN);
    }

    /**
     * Antenna direction in degrees, or 0 for an omnidirectional antenna
     */
    public int getDirection()
    {
        return get(DIRECTIVITY) * 45;
    }

    @Override
    public String toString()
    {
        return "POWER:" + getPower() + "W HEIGHT:" + getHeight() + "FT GAIN:" + getGain() + "DB ANTENNA:" +
            getDirectivity(get(DIRECTIVITY));
    }
}
