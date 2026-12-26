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
import java.util.StringJoiner;

/**
 * Raw GPS position fix (GGA): time, position, quality and altitude
 */
public class RawGPSFix extends RawGPSPosition
{
    private static final int TIME = 1;
    private static final int LATITUDE = 2;
    private static final int QUALITY = 6;
    private static final int SATELLITES = 7;
    private static final int ALTITUDE = 9;

    /**
     * Constructs an instance
     */
    public RawGPSFix(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp, LATITUDE);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.NMEA_GGA;
    }

    @Override
    public boolean hasFix()
    {
        return getNumber(QUALITY) > 0;
    }

    /**
     * Time of the position
     */
    public String getFixTime()
    {
        return getTime(TIME);
    }

    /**
     * Number of satellites used, or NaN
     */
    public double getSatellites()
    {
        return getNumber(SATELLITES);
    }

    /**
     * Altitude in meters, or NaN
     */
    public double getAltitude()
    {
        return getNumber(ALTITUDE);
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = describe();
        add(joiner, "TIME", getFixTime());
        add(joiner, "SATELLITES", getField(SATELLITES));
        add(joiner, "ALTITUDE", getField(ALTITUDE).isEmpty() ? "" : getField(ALTITUDE) + " M");
        return joiner.toString();
    }
}
