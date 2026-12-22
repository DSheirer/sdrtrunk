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

import io.github.dsheirer.map.GeoPosition;

/**
 * Message that can report the location of a station, object or item
 */
public interface ILocatedMessage
{
    double KNOTS_TO_KPH = 1.852;

    /**
     * Indicates if the message has a valid position
     */
    boolean hasPosition();

    /**
     * Position, or null if the message doesn't have a valid position
     */
    GeoPosition getGeoPosition();

    /**
     * Course in degrees, or 0 when it's not known
     */
    default double getCourse()
    {
        return 0;
    }

    /**
     * Speed in knots, or 0 when it's not known
     */
    default double getSpeedKnots()
    {
        return 0;
    }

    /**
     * Speed in kilometers per hour, or 0 when it's not known
     */
    default double getSpeedKph()
    {
        return getSpeedKnots() * KNOTS_TO_KPH;
    }

    /**
     * Name of the object or item that is at the position, or null when it's the source station's position.
     */
    default String getLocatedName()
    {
        return null;
    }

    /**
     * Formats the position
     */
    static String format(GeoPosition position)
    {
        return String.format("%.5f %.5f", position.getLatitude(), position.getLongitude());
    }
}
