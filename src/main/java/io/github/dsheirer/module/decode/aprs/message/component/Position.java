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

import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Position with a map symbol, in one of the APRS position formats.
 */
public abstract class Position
{
    private final InformationField mInformation;
    private final int mStart;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the position
     */
    protected Position(InformationField information, int start)
    {
        mInformation = information;
        mStart = start;
    }

    /**
     * Creates the position with the format that the content indicates: an uncompressed position starts with a digit
     * and a compressed position starts with a symbol table identifier that isn't a digit.
     * @param information field
     * @param start octet of the position
     * @return position, that can be invalid
     */
    public static Position create(InformationField information, int start)
    {
        return information.isDigit(start) ? new UncompressedPosition(information, start) :
            new CompressedPosition(information, start);
    }

    protected InformationField getInformation()
    {
        return mInformation;
    }

    protected int getStart()
    {
        return mStart;
    }

    /**
     * Length of the position in octets
     */
    public abstract int getLength();

    /**
     * Indicates if the format, coordinates and symbol are valid
     */
    public abstract boolean isValid();

    /**
     * Latitude in decimal degrees, positive north.  Only for a valid position.
     */
    public abstract double getLatitude();

    /**
     * Longitude in decimal degrees, positive east.  Only for a valid position.
     */
    public abstract double getLongitude();

    /**
     * Number of position digits that the station omits to be ambiguous, 0 - 4.
     */
    public int getAmbiguity()
    {
        return 0;
    }

    /**
     * Map symbol
     */
    public abstract APRSSymbol getSymbol();

    /**
     * Geographic position
     */
    public GeoPosition getGeoPosition()
    {
        return new GeoPosition(getLatitude(), getLongitude());
    }

    /**
     * Combines degrees and minutes to decimal degrees.
     */
    protected static double toDegrees(int degrees, double minutes, boolean positive)
    {
        double value = degrees + minutes / 60.0;
        return positive ? value : -value;
    }

    /**
     * Minutes from the digits, substituting the middle of the range for the digits that are omitted by ambiguity.
     */
    protected static double toMinutes(int tens, int units, int tenths, int hundredths, int ambiguity)
    {
        return switch(ambiguity)
        {
            case 0 -> tens * 10 + units + tenths / 10.0 + hundredths / 100.0;
            case 1 -> tens * 10 + units + tenths / 10.0 + 0.05;
            case 2 -> tens * 10 + units + 0.5;
            case 3 -> tens * 10 + 5.0;
            default -> 30.0;
        };
    }
}
