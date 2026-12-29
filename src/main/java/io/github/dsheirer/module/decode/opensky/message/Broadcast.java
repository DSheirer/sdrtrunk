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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.map.GeoPosition;
import java.util.Locale;

/**
 * Broadcast from a site to all units
 */
public abstract class Broadcast extends LinkMessage
{
    static final int DISCRIMINATOR = 0x2A;
    private static final IntField OPCODE = IntField.length8(8);
    private static final double DEGREES = 1E4;

    protected Broadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /**
     * Type of broadcast
     */
    public int getOpcode()
    {
        return getMessage().getInt(OPCODE);
    }

    /**
     * Position in units of 0.0001 degree.  It's the value that the operator entered, and some of the observed sites'
     * values are wrong.
     * @return position or null if it isn't valid
     */
    protected GeoPosition getPosition(FragmentedIntField latitudeField, FragmentedIntField longitudeField)
    {
        return getPosition(latitudeField, longitudeField, 0);
    }

    /**
     * Position, as above, with the fields offset by a number of bits
     */
    protected GeoPosition getPosition(FragmentedIntField latitudeField, FragmentedIntField longitudeField, int offset)
    {
        double latitude = getMessage().getInt(latitudeField, offset) / DEGREES;
        double longitude = getMessage().getInt(longitudeField, offset) / DEGREES;
        boolean valid = Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180 && (latitude != 0 || longitude != 0);
        return valid ? new GeoPosition(latitude, longitude) : null;
    }

    /**
     * Formats a position, e.g. "32.7799, -96.8023", or an empty string for null
     */
    protected static String format(GeoPosition position)
    {
        return position == null ? "" :
            String.format(Locale.US, "%.4f, %.4f", position.getLatitude(), position.getLongitude());
    }
}
