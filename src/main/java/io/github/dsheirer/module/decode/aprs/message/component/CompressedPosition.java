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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Compressed position: /YYYYXXXX$csT with the symbol table identifier, base 91 latitude and longitude, symbol code, and
 * two characters whose content is indicated by the compression type: course and speed, radio range or altitude.
 */
public class CompressedPosition extends Position
{
    private static final int LENGTH = 13;
    private static final IntField SYMBOL_TABLE = IntField.length8(0);
    private static final IntField LATITUDE = IntField.length32(8);
    private static final IntField LONGITUDE = IntField.length32(40);
    private static final IntField SYMBOL_CODE = IntField.length8(72);
    private static final IntField COURSE = IntField.length8(80);
    private static final IntField SPEED = IntField.length8(88);
    private static final IntField COURSE_SPEED = IntField.length16(80);
    private static final IntField COMPRESSION_TYPE = IntField.length8(96);
    private static final double LATITUDE_SCALE = 380926.0;
    private static final double LONGITUDE_SCALE = 190463.0;
    //Compression type NMEA source bits and the value for a GGA sentence
    private static final int NMEA_SOURCE_MASK = 0x18;
    private static final int NMEA_SOURCE_GGA = 0x10;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the position
     */
    public CompressedPosition(InformationField information, int start)
    {
        super(information, start);
    }

    @Override
    public int getLength()
    {
        return LENGTH;
    }

    @Override
    public boolean isValid()
    {
        InformationField information = getInformation();
        int table = information.getInt(SYMBOL_TABLE, getStart());
        return information.contains(COMPRESSION_TYPE, getStart()) && !(table >= '0' && table <= '9') &&
            getSymbol().isValid() && information.getBase91(LATITUDE, getStart()) != InformationField.INVALID &&
            information.getBase91(LONGITUDE, getStart()) != InformationField.INVALID && getLatitude() >= -90.0 &&
            getLongitude() <= 180.0;
    }

    @Override
    public double getLatitude()
    {
        return 90.0 - getInformation().getBase91(LATITUDE, getStart()) / LATITUDE_SCALE;
    }

    @Override
    public double getLongitude()
    {
        return getInformation().getBase91(LONGITUDE, getStart()) / LONGITUDE_SCALE - 180.0;
    }

    /**
     * Map symbol.  A numeric overlay is sent as a letter a - j so that it differs from an uncompressed position.
     */
    @Override
    public APRSSymbol getSymbol()
    {
        int table = getInformation().getInt(SYMBOL_TABLE, getStart());

        if(table >= 'a' && table <= 'j')
        {
            table = table - 'a' + '0';
        }

        return new APRSSymbol((char)table, (char)getInformation().getInt(SYMBOL_CODE, getStart()));
    }

    /**
     * Indicates if the course/speed characters have content
     */
    private boolean hasCourseSpeedField()
    {
        return getInformation().getBase91(COURSE_SPEED, getStart()) != InformationField.INVALID;
    }

    /**
     * Indicates if the position has an altitude
     */
    public boolean hasAltitude()
    {
        int type = getInformation().getInt(COMPRESSION_TYPE, getStart()) - '!';
        return hasCourseSpeedField() && type >= 0 && (type & NMEA_SOURCE_MASK) == NMEA_SOURCE_GGA;
    }

    /**
     * Altitude in feet
     */
    public double getAltitude()
    {
        return Math.pow(1.002, getInformation().getBase91(COURSE_SPEED, getStart()));
    }

    /**
     * Indicates if the position has a pre-calculated radio range
     */
    public boolean hasRange()
    {
        return hasCourseSpeedField() && !hasAltitude() && getInformation().getInt(COURSE, getStart()) == '{';
    }

    /**
     * Radio range in miles
     */
    public double getRange()
    {
        return 2.0 * Math.pow(1.08, getInformation().getBase91(SPEED, getStart()));
    }

    /**
     * Indicates if the position has a course and speed
     */
    public boolean hasCourseSpeed()
    {
        return hasCourseSpeedField() && !hasAltitude() && !hasRange();
    }

    /**
     * Course in degrees
     */
    public int getCourse()
    {
        return getInformation().getBase91(COURSE, getStart()) * 4;
    }

    /**
     * Speed in knots, or in miles per hour for the wind speed of a weather station.
     */
    public double getSpeed()
    {
        return Math.pow(1.08, getInformation().getBase91(SPEED, getStart())) - 1.0;
    }
}
