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
import io.github.dsheirer.bits.LongField;
import java.util.Locale;
import java.util.Objects;

/**
 * Position record of 42 octets, excluding any source or service header.  The least significant octet of a number is first.
 */
public final class PositionRecord extends MessageFields
{
    static final int LENGTH = 42;
    private static final IntField HEADER = IntField.length8(0);
    private static final int HEADER_COUNT = 2;
    private static final LongField DOUBLE = LongField.length64(16);
    private static final int DOUBLE_COUNT = 3;
    private static final int LATITUDE = 0;
    private static final int LONGITUDE = 1;
    private static final FragmentedIntField WORD = LinkMessage.littleEndian32(208);
    private static final int WORD_COUNT = 4;
    private static final FragmentedIntField UTC_SECONDS = LinkMessage.littleEndian32(208);
    private static final FragmentedIntField EAST_VELOCITY = LinkMessage.littleEndian32(240);
    private static final FragmentedIntField NORTH_VELOCITY = LinkMessage.littleEndian32(272);
    //Everything that follows the coordinates
    private static final LongField THIRD_DOUBLE = LongField.length64(144);
    private static final LongField FIRST_WORDS = LongField.length64(208);
    private static final LongField LAST_WORDS = LongField.length64(272);

    PositionRecord(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /** Zero is also used for site coordinates and aged records. It cannot establish a current GPS fix. */
    public enum PositionStatus
    {
        NORMAL, NO_FIX, UNAVAILABLE, UNKNOWN
    }

    public int getHeaderOctet(int index)
    {
        return getInt(HEADER, HEADER.width() * Objects.checkIndex(index, HEADER_COUNT));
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
        return Double.longBitsToDouble(Long.reverseBytes(getLong(DOUBLE,
            DOUBLE.width() * Objects.checkIndex(index, DOUBLE_COUNT))));
    }

    public long getUnsignedWord(int index)
    {
        return Integer.toUnsignedLong(getInt(WORD, 32 * Objects.checkIndex(index, WORD_COUNT)));
    }

    private float getFloat(FragmentedIntField field)
    {
        return Float.intBitsToFloat(getInt(field));
    }

    public double getLatitudeDegrees()
    {
        return Math.toDegrees(getDouble(LATITUDE));
    }

    public double getLongitudeDegrees()
    {
        return Math.toDegrees(getDouble(LONGITUDE));
    }

    public float getUtcSecondsOfDay()
    {
        return getFloat(UTC_SECONDS);
    }

    /** East component of the velocity, in meters per second.  The units are inferred. */
    public float getEastVelocity()
    {
        return getFloat(EAST_VELOCITY);
    }

    /** North component of the velocity, in meters per second.  The units are inferred. */
    public float getNorthVelocity()
    {
        return getFloat(NORTH_VELOCITY);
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
        return hasPlausiblePosition() && getHeaderOctet(1) == 0 && getLong(THIRD_DOUBLE) == 0 &&
            getLong(FIRST_WORDS) == 0 && getLong(LAST_WORDS) == 0;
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
                sb.append(" VELOCITY E:").append(getEastVelocity()).append(" N:").append(getNorthVelocity())
                    .append(" M/S");
            }
        }
        return sb.toString();
    }
}
