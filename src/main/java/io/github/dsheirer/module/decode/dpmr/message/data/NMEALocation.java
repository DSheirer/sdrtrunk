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

package io.github.dsheirer.module.decode.dpmr.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * NMEA (IEC EN 61162-1) location (clause 5.6.6) assembled from the 64-bit data blocks of the one or two NMEA
 * formatted Appended_Data frames that follow a UDT (or short data) header.  Appended data #1 carries the position and
 * appended data #2, when sent, carries the UTC time, speed and course.  The identifiers are those of the header, where
 * the calling (from) party is the radio that reports its location.
 */
public class NMEALocation extends DPMRMessage
{
    private static final double KNOTS_TO_KPH = 1.852;
    private static final int BLOCK_LENGTH = 64;
    //Appended data #1 (position)
    private static final int ENCRYPTED = 0;
    private static final int NORTH = 1;
    private static final int EAST = 2;
    private static final IntField LATITUDE_DEGREES = IntField.length7(3);
    private static final IntField LATITUDE_MINUTES_FRACTION = IntField.length14(10);
    private static final IntField LONGITUDE_DEGREES = IntField.length8(24);
    private static final IntField LONGITUDE_MINUTES_FRACTION = IntField.length14(32);
    private static final IntField LONGITUDE_MINUTES = IntField.length6(46);
    private static final IntField LATITUDE_MINUTES = IntField.length6(52);
    private static final int FIX_VALID = 63;
    //Appended data #2 (time, speed and course)
    private static final IntField UTC_HOURS = IntField.length5(64);
    private static final IntField UTC_MINUTES = IntField.length6(69);
    private static final IntField UTC_SECONDS = IntField.length6(75);
    private static final IntField SPEED = IntField.length7(81);
    private static final IntField COURSE = IntField.length9(88);
    private final List<Identifier> mIdentifiers;
    private GeoPosition mGeoPosition;

    /**
     * Constructs an instance
     * @param message concatenated 64-bit data blocks of the NMEA appended data frames (64 or 128 bits)
     * @param timestamp of the final appended data frame
     * @param identifiers of the header (calling and called parties)
     */
    public NMEALocation(CorrectedBinaryMessage message, long timestamp, List<Identifier> identifiers)
    {
        super(message, timestamp, true);
        mIdentifiers = new ArrayList<>(identifiers);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.NMEA_LOCATION;
    }

    /**
     * Indicates if the location is encrypted.
     */
    public boolean isEncrypted()
    {
        return getMessage().get(ENCRYPTED);
    }

    /**
     * Indicates if the GPS quality indicator shows a valid fix.
     */
    public boolean isFixValid()
    {
        return getMessage().get(FIX_VALID);
    }

    /**
     * Indicates if the location can be plotted: a valid fix, not encrypted and the field values in range.
     */
    public boolean isPositionValid()
    {
        return isFixValid() && !isEncrypted() &&
            getMessage().getInt(LATITUDE_DEGREES) <= 89 && getMessage().getInt(LATITUDE_MINUTES) <= 59 &&
            getMessage().getInt(LATITUDE_MINUTES_FRACTION) <= 9999 &&
            getMessage().getInt(LONGITUDE_DEGREES) <= 179 && getMessage().getInt(LONGITUDE_MINUTES) <= 59 &&
            getMessage().getInt(LONGITUDE_MINUTES_FRACTION) <= 9999;
    }

    /**
     * Latitude in decimal degrees (positive north).
     */
    public double getLatitude()
    {
        double minutes = getMessage().getInt(LATITUDE_MINUTES) +
            getMessage().getInt(LATITUDE_MINUTES_FRACTION) / 10000.0;
        double degrees = getMessage().getInt(LATITUDE_DEGREES) + minutes / 60.0;
        return getMessage().get(NORTH) ? degrees : -degrees;
    }

    /**
     * Longitude in decimal degrees (positive east).
     */
    public double getLongitude()
    {
        double minutes = getMessage().getInt(LONGITUDE_MINUTES) +
            getMessage().getInt(LONGITUDE_MINUTES_FRACTION) / 10000.0;
        double degrees = getMessage().getInt(LONGITUDE_DEGREES) + minutes / 60.0;
        return getMessage().get(EAST) ? degrees : -degrees;
    }

    /**
     * Position for plotting on the map.
     */
    public GeoPosition getLocation()
    {
        if(mGeoPosition == null)
        {
            mGeoPosition = new GeoPosition(getLatitude(), getLongitude());
        }

        return mGeoPosition;
    }

    /**
     * Indicates if appended data #2 (UTC time, speed and course) was sent.
     */
    public boolean hasTimeSpeedCourse()
    {
        return getMessage().size() >= 2 * BLOCK_LENGTH;
    }

    /**
     * UTC time (hh:mm:ss) of the fix from appended data #2.
     */
    public String getTime()
    {
        return String.format("%02d:%02d:%02d", getMessage().getInt(UTC_HOURS), getMessage().getInt(UTC_MINUTES),
            getMessage().getInt(UTC_SECONDS));
    }

    /**
     * Speed over ground in knots from appended data #2.
     */
    public int getSpeedKnots()
    {
        return getMessage().getInt(SPEED);
    }

    /**
     * Speed over ground in kilometers per hour from appended data #2.
     */
    public double getSpeed()
    {
        return getSpeedKnots() * KNOTS_TO_KPH;
    }

    /**
     * Course over ground in degrees (0 - 360) from appended data #2.
     */
    public int getCourse()
    {
        return getMessage().getInt(COURSE);
    }

    /**
     * Formatted location, fix and (when sent) time, speed and course.
     */
    public String getDetails()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("LAT:%.5f LON:%.5f", getLatitude(), getLongitude()));
        sb.append(isFixValid() ? " FIX" : " NO FIX");

        if(isEncrypted())
        {
            sb.append(" ENCRYPTED");
        }

        if(hasTimeSpeedCourse())
        {
            sb.append(" UTC:").append(getTime()).append(" SPEED:").append(getSpeedKnots()).append("KTS COURSE:")
                .append(getCourse());
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" ").append(getDetails()).toString();
    }
}
