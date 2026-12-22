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
 * Raw GPS waypoint (WPL): position and name of a waypoint
 */
public class RawGPSWaypoint extends RawGPSPosition
{
    private static final int LATITUDE = 1;
    private static final int NAME = 5;

    /**
     * Constructs an instance
     */
    public RawGPSWaypoint(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp, LATITUDE);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.NMEA_WPL;
    }

    @Override
    public boolean hasFix()
    {
        return true;
    }

    @Override
    public String getLocatedName()
    {
        return getField(NAME);
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = describe();
        add(joiner, "NAME", getLocatedName());
        return joiner.toString();
    }
}
