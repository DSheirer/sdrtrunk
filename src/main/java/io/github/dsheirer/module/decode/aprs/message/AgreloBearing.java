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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.component.BearingReport;

/**
 * Agrelo DFJr direction finder: a three digit bearing, a slash and a quality digit.
 */
public class AgreloBearing extends APRSMessage
{
    private static final IntField BEARING = IntField.length24(8);
    private static final IntField SEPARATOR = IntField.length8(32);
    private static final IntField QUALITY = IntField.length8(40);

    /**
     * Constructs an instance
     */
    public AgreloBearing(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.AGRELO_BEARING;
    }

    /**
     * Indicates if the bearing and quality are valid
     */
    public boolean hasBearing()
    {
        return getBearing() >= 0 && getBearing() <= 360 && getInformation().getInt(SEPARATOR, 0) == '/' &&
            getQuality() >= 0;
    }

    /**
     * Magnetic bearing to the signal in degrees
     */
    public int getBearing()
    {
        return getInformation().getDecimal(BEARING, 0);
    }

    /**
     * Quality from 0 (useless) to 9 (best)
     */
    public int getQuality()
    {
        return getInformation().getDecimal(QUALITY, 0);
    }

    @Override
    public String getDetails()
    {
        return hasBearing() ? "BEARING:" + getBearing() + " DEG ACCURACY:" + BearingReport.getAccuracy(getQuality()) :
            "INVALID BEARING";
    }
}
