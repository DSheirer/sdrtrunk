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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/** Position record of 42 octets, excluding any source or service header. */
public final class PositionRecord
{
    static final int LENGTH = 42;
    private final ByteBuffer mData;

    PositionRecord(byte[] data, int offset)
    {
        mData = ByteBuffer.wrap(data, offset, LENGTH).slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    public int getHeaderOctet(int index)
    {
        return Byte.toUnsignedInt(mData.get(java.util.Objects.checkIndex(index, 2)));
    }

    /** Zero is also used for site coordinates and aged records. It cannot establish a current GPS fix. */
    public enum PositionStatus
    {
        NORMAL, NO_FIX, UNAVAILABLE, UNKNOWN
    }

    public PositionStatus getPositionStatus()
    {
        return switch(getHeaderOctet(0))
        {
            case 0 -> PositionStatus.NORMAL;
            case 8 -> PositionStatus.NO_FIX;
            case 255 -> getHeaderOctet(1) == 255 ? PositionStatus.UNAVAILABLE : PositionStatus.UNKNOWN;
            default -> PositionStatus.UNKNOWN;
        };
    }

    public double getDouble(int index)
    {
        return mData.getDouble(2 + 8 * java.util.Objects.checkIndex(index, 3));
    }

    public long getUnsignedWord(int index)
    {
        return Integer.toUnsignedLong(mData.getInt(26 + 4 * java.util.Objects.checkIndex(index, 4)));
    }

    public double getLatitudeDegrees()
    {
        return Math.toDegrees(getDouble(0));
    }

    public double getLongitudeDegrees()
    {
        return Math.toDegrees(getDouble(1));
    }

    public float getUtcSecondsOfDay()
    {
        return mData.getFloat(26);
    }

    /** East component of the velocity.  The units are unknown. */
    public float getEastVelocity()
    {
        return mData.getFloat(30);
    }

    /** North component of the velocity.  The units are unknown. */
    public float getNorthVelocity()
    {
        return mData.getFloat(34);
    }

    /** Display only plausible positions with normal status. Suppress empty records. */
    public boolean hasPlausiblePosition()
    {
        double latitude = getLatitudeDegrees();
        double longitude = getLongitudeDegrees();
        return getPositionStatus() == PositionStatus.NORMAL && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180 &&
            (latitude != 0 || longitude != 0);
    }

    /**
     * Site fallback writes only the coordinates into an otherwise zero record.
     * A stationary midnight fix with this same pattern is indistinguishable.
     */
    public boolean isPossibleSiteFallback()
    {
        return hasPlausiblePosition() && getHeaderOctet(1) == 0 && mData.getLong(18) == 0 &&
            mData.getLong(26) == 0 && mData.getLong(34) == 0;
    }

    String describe(boolean allowSiteFallback, boolean site)
    {
        StringBuilder sb = new StringBuilder();
        if(getPositionStatus() != PositionStatus.UNKNOWN)
        {
            sb.append(" STATUS:").append(getPositionStatus());
        }
        if(hasPlausiblePosition())
        {
            sb.append(String.format(Locale.ROOT, " CANDIDATE POSITION:%.6f,%.6f", getLatitudeDegrees(),
                getLongitudeDegrees()));
        }
        if(allowSiteFallback && isPossibleSiteFallback())
        {
            sb.append(" POSSIBLE SITE FALLBACK");
        }
        else if(!site && hasPlausiblePosition())
        {
            float seconds = getUtcSecondsOfDay();
            if(seconds >= 0 && seconds < 86400)
            {
                sb.append(" UTC SECONDS:").append(seconds);
            }
            if(Float.isFinite(getEastVelocity()) && Float.isFinite(getNorthVelocity()))
            {
                sb.append(" VELOCITY E:").append(getEastVelocity()).append(" N:").append(getNorthVelocity());
            }
        }
        return sb.toString();
    }
}
