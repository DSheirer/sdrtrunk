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
 * Pre-calculated radio range data extension: RNGrrrr
 */
public class RadioRange extends DataExtension
{
    private static final IntField RANGE = IntField.length32(24);

    /**
     * Constructs an instance
     */
    public RadioRange(InformationField information, int start)
    {
        super(information, start);
    }

    @Override
    public boolean isValid()
    {
        return getRange() >= 0;
    }

    /**
     * Range in miles
     */
    public int getRange()
    {
        return getInformation().getDecimal(RANGE, getStart());
    }

    @Override
    public String toString()
    {
        return "RANGE:" + getRange() + " MILES";
    }
}
