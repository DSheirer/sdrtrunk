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

package io.github.dsheirer.module.decode.m17.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.map.GeoPosition;
import java.util.Locale;

/**
 * Position carried by the link setup metadata field.
 */
public class GNSSPosition
{
    private static final double COORDINATE_SCALE = 8388607.0;
    private final CorrectedBinaryMessage mMessage;
    private final int mOffset;

    /**
     * Constructs an instance
     * @param message link setup
     * @param offset of the metadata field
     */
    GNSSPosition(CorrectedBinaryMessage message, int offset)
    {
        mMessage = message;
        mOffset = offset;
    }

    private int getInt(int start, int length)
    {
        return mMessage.getInt(mOffset + start, mOffset + start + length - 1);
    }

    /**
     * Signed 24-bit coordinate as a fraction of its range
     */
    private double getCoordinate(int start)
    {
        int value = getInt(start, 24);

        if(value >= 0x800000)
        {
            value -= 0x1000000;
        }

        return Math.max(value / COORDINATE_SCALE, -1.0);
    }

    /**
     * Station type: fixed, mobile or handheld
     */
    public String getStationType()
    {
        return switch(getInt(4, 4))
        {
            case 0 -> "FIXED";
            case 1 -> "MOBILE";
            case 2 -> "HANDHELD";
            default -> "OTHER";
        };
    }

    /**
     * Indicates if the latitude and longitude are valid
     */
    public boolean isPositionValid()
    {
        return mMessage.get(mOffset + 8);
    }

    public boolean hasAltitude()
    {
        return mMessage.get(mOffset + 9);
    }

    /**
     * Indicates if the speed and bearing are valid
     */
    public boolean hasVelocity()
    {
        return mMessage.get(mOffset + 10);
    }

    /**
     * Bearing in degrees
     */
    public int getBearing()
    {
        return getInt(15, 9);
    }

    public double getLatitude()
    {
        return getCoordinate(24) * 90.0;
    }

    public double getLongitude()
    {
        return getCoordinate(48) * 180.0;
    }

    /**
     * Altitude in meters
     */
    public double getAltitude()
    {
        return getInt(72, 16) * 0.5 - 500.0;
    }

    /**
     * Speed in kilometers per hour
     */
    public double getSpeed()
    {
        return getInt(88, 12) * 0.5;
    }

    public GeoPosition getLocation()
    {
        return new GeoPosition(getLatitude(), getLongitude());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder(getStationType());

        if(isPositionValid())
        {
            sb.append(String.format(Locale.US, " %.5f %.5f", getLatitude(), getLongitude()));
        }
        else
        {
            sb.append(" NO POSITION");
        }

        if(hasAltitude())
        {
            sb.append(String.format(Locale.US, " ALTITUDE:%.1f M", getAltitude()));
        }

        if(hasVelocity())
        {
            sb.append(String.format(Locale.US, " SPEED:%.1f KPH BEARING:%d", getSpeed(), getBearing()));
        }

        return sb.toString();
    }
}
