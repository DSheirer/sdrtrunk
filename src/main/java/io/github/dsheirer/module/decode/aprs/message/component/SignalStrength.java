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
 * Direction finding omnidirectional signal strength data extension: DFSshgd
 */
public class SignalStrength extends DataExtension
{
    private static final IntField STRENGTH = IntField.length8(24);
    private static final IntField HEIGHT = IntField.length8(32);
    private static final IntField GAIN = IntField.length8(40);
    private static final IntField DIRECTIVITY = IntField.length8(48);

    /**
     * Constructs an instance
     */
    public SignalStrength(InformationField information, int start)
    {
        super(information, start);
    }

    private int get(IntField field)
    {
        return getInformation().getDecimal(field, getStart());
    }

    @Override
    public boolean isValid()
    {
        return get(STRENGTH) >= 0 && PowerHeightGain.getHeightCode(getInformation(), getStart(), HEIGHT) >= 0 &&
            get(GAIN) >= 0 && PowerHeightGain.isDirectivity(get(DIRECTIVITY));
    }

    /**
     * Received signal strength in S units
     */
    public int getStrength()
    {
        return get(STRENGTH);
    }

    /**
     * Antenna height above average terrain in feet
     */
    public int getHeight()
    {
        return PowerHeightGain.getHeight(PowerHeightGain.getHeightCode(getInformation(), getStart(), HEIGHT));
    }

    /**
     * Antenna gain in decibels
     */
    public int getGain()
    {
        return get(GAIN);
    }

    @Override
    public String toString()
    {
        return "SIGNAL:S" + getStrength() + " HEIGHT:" + getHeight() + "FT GAIN:" + getGain() + "DB ANTENNA:" +
            PowerHeightGain.getDirectivity(get(DIRECTIVITY));
    }
}
