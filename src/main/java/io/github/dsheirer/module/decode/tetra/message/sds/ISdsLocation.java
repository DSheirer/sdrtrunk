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


package io.github.dsheirer.module.decode.tetra.message.sds;

/**
 * Short data content that reports the location of a terminal and can be plotted on the map
 */
public interface ISdsLocation
{
    /**
     * Indicates if the content carries a usable position
     */
    boolean hasPosition();

    /**
     * Latitude in degrees, positive north of the equator
     */
    double getLatitude();

    /**
     * Longitude in degrees, positive east of the zero meridian
     */
    double getLongitude();

    /**
     * Horizontal speed in km/h, or null if not reported
     */
    Double getSpeed();

    /**
     * Direction of travel in degrees clockwise from north, or null if not reported
     */
    Double getHeading();

    /**
     * Location summary for a decode event
     */
    String getLocationSummary();

    /**
     * SSI of the terminal the location is about when the content identifies it, otherwise 0 (ie the sender)
     */
    default int getTerminalSsi()
    {
        return 0;
    }
}
