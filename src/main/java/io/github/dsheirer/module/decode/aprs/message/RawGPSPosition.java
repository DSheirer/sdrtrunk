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
import io.github.dsheirer.map.GeoPosition;
import java.util.StringJoiner;

/**
 * Base class for the NMEA 0183 sentences that have a position.
 */
public abstract class RawGPSPosition extends RawGPS implements ILocatedMessage
{
    private final double mLatitude;
    private final double mLongitude;

    /**
     * Constructs an instance
     * @param latitudeField index, that is followed by the longitude field
     */
    protected RawGPSPosition(BinaryMessage message, boolean valid, long timestamp, int latitudeField)
    {
        super(message, valid, timestamp);
        mLatitude = getAngle(latitudeField, "N", "S", 90);
        mLongitude = getAngle(latitudeField + 2, "E", "W", 180);
    }

    /**
     * Indicates if the GPS receiver has a position fix
     */
    public abstract boolean hasFix();

    @Override
    public boolean hasPosition()
    {
        return hasFix() && isChecksumValid() && !Double.isNaN(mLatitude) && !Double.isNaN(mLongitude);
    }

    @Override
    public GeoPosition getGeoPosition()
    {
        return hasPosition() ? new GeoPosition(mLatitude, mLongitude) : null;
    }

    /**
     * Starts the description
     */
    protected StringJoiner describe()
    {
        StringJoiner joiner = new StringJoiner(" ");
        joiner.add(!isChecksumValid() ? "CHECKSUM ERROR" : !hasFix() ? "NO FIX" :
            hasPosition() ? ILocatedMessage.format(getGeoPosition()) : "INVALID POSITION");
        return joiner;
    }

    /**
     * Adds a value to the description if it's available
     */
    protected static void add(StringJoiner joiner, String label, String value)
    {
        if(!value.isEmpty())
        {
            joiner.add(label + ":" + value);
        }
    }
}
