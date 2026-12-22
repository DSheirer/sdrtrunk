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
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Maidenhead (grid) locator with four or six characters, ie IO91SX.
 */
public class MaidenheadLocator
{
    private static final int SQUARE_LENGTH = 4;
    private static final int SUBSQUARE_LENGTH = 6;
    private static final IntField LONGITUDE_FIELD = IntField.length8(0);
    private static final IntField LATITUDE_FIELD = IntField.length8(8);
    private static final IntField LONGITUDE_SQUARE = IntField.length8(16);
    private static final IntField LATITUDE_SQUARE = IntField.length8(24);
    private static final IntField LONGITUDE_SUBSQUARE = IntField.length8(32);
    private static final IntField LATITUDE_SUBSQUARE = IntField.length8(40);

    private final InformationField mInformation;
    private final int mStart;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the locator
     */
    public MaidenheadLocator(InformationField information, int start)
    {
        mInformation = information;
        mStart = start;
    }

    /**
     * Letter value where A is 0, without regard to case, or -1 if it's not a letter up to the maximum value
     */
    private int getLetter(IntField field, int maximum)
    {
        int value = mInformation.getInt(field, mStart);
        value = value >= 'a' && value <= 'z' ? value - 'a' : value - 'A';
        return value >= 0 && value <= maximum ? value : -1;
    }

    private int getDigit(IntField field)
    {
        return mInformation.getDecimal(field, mStart);
    }

    private boolean hasSubsquare()
    {
        return getLetter(LONGITUDE_SUBSQUARE, 23) >= 0 && getLetter(LATITUDE_SUBSQUARE, 23) >= 0;
    }

    /**
     * Length of the locator in octets
     */
    public int getLength()
    {
        return hasSubsquare() ? SUBSQUARE_LENGTH : SQUARE_LENGTH;
    }

    /**
     * Indicates if the content is a locator
     */
    public boolean isValid()
    {
        return getLetter(LONGITUDE_FIELD, 17) >= 0 && getLetter(LATITUDE_FIELD, 17) >= 0 &&
            getDigit(LONGITUDE_SQUARE) >= 0 && getDigit(LATITUDE_SQUARE) >= 0;
    }

    /**
     * Position at the center of the square or subsquare
     */
    public GeoPosition getGeoPosition()
    {
        double longitude = getLetter(LONGITUDE_FIELD, 17) * 20.0 + getDigit(LONGITUDE_SQUARE) * 2.0 - 180.0;
        double latitude = getLetter(LATITUDE_FIELD, 17) * 10.0 + getDigit(LATITUDE_SQUARE) - 90.0;

        if(hasSubsquare())
        {
            longitude += (getLetter(LONGITUDE_SUBSQUARE, 23) + 0.5) / 12.0;
            latitude += (getLetter(LATITUDE_SUBSQUARE, 23) + 0.5) / 24.0;
        }
        else
        {
            longitude += 1.0;
            latitude += 0.5;
        }

        return new GeoPosition(latitude, longitude);
    }

    @Override
    public String toString()
    {
        return mInformation.getText(mStart, mStart + getLength()).toUpperCase();
    }
}
