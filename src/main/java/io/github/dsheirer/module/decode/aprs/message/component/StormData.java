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
import java.util.StringJoiner;

/**
 * Storm data that follows the course and speed of a hurricane or tropical storm:
 * /ST/WWW^GGG/PPPP&gt;RRR&amp;rrr%ggg, where the fields that start with ^ and later are optional.
 */
public class StormData
{
    private static final IntField SEPARATOR = IntField.length8(0);
    private static final IntField TYPE = IntField.length16(8);
    private static final IntField TYPE_SEPARATOR = IntField.length8(24);
    private static final IntField SUSTAINED_WIND = IntField.length24(32);
    private static final int OPTIONAL_FIELDS_START = 7;
    private static final int TROPICAL_STORM = 'T' << 8 | 'S';
    private static final int HURRICANE = 'H' << 8 | 'C';
    private static final int TROPICAL_DEPRESSION = 'T' << 8 | 'D';
    //Optional field values, relative to the field's identifying character
    private static final IntField VALUE_3 = IntField.length24(8);
    private static final IntField VALUE_4 = IntField.length32(8);

    private final InformationField mInformation;
    private final int mStart;
    private int mGust = InformationField.INVALID;
    private int mPressure = InformationField.INVALID;
    private int mHurricaneRadius = InformationField.INVALID;
    private int mStormRadius = InformationField.INVALID;
    private int mGaleRadius = InformationField.INVALID;
    private int mEnd;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the separator that precedes the storm type
     */
    public StormData(InformationField information, int start)
    {
        mInformation = information;
        mStart = start;
        mEnd = start + OPTIONAL_FIELDS_START;
        boolean more = true;

        while(more)
        {
            int identifier = information.getOctet(mEnd);
            int value = information.getDecimal(identifier == '/' ? VALUE_4 : VALUE_3, mEnd);
            more = value != InformationField.INVALID;

            if(more)
            {
                switch(identifier)
                {
                    case '^' -> mGust = value;
                    case '/' -> mPressure = value;
                    case '>' -> mHurricaneRadius = value;
                    case '&' -> mStormRadius = value;
                    case '%' -> mGaleRadius = value;
                    default -> more = false;
                }
            }

            if(more)
            {
                mEnd += identifier == '/' ? 5 : 4;
            }
        }
    }

    /**
     * Octet that follows the storm data
     */
    public int getEnd()
    {
        return mEnd;
    }

    /**
     * Indicates if the content is storm data
     */
    public boolean isValid()
    {
        int type = mInformation.getInt(TYPE, mStart);
        return mInformation.getInt(SEPARATOR, mStart) == '/' && mInformation.getInt(TYPE_SEPARATOR, mStart) == '/' &&
            (type == TROPICAL_STORM || type == HURRICANE || type == TROPICAL_DEPRESSION) && getSustainedWind() >= 0;
    }

    /**
     * Storm type description
     */
    public String getType()
    {
        return switch(mInformation.getInt(TYPE, mStart))
        {
            case TROPICAL_STORM -> "TROPICAL STORM";
            case HURRICANE -> "HURRICANE";
            default -> "TROPICAL DEPRESSION";
        };
    }

    /**
     * Sustained wind speed in knots
     */
    public int getSustainedWind()
    {
        return mInformation.getDecimal(SUSTAINED_WIND, mStart);
    }

    /**
     * Peak wind gust in knots, or InformationField.INVALID
     */
    public int getGust()
    {
        return mGust;
    }

    /**
     * Central pressure in millibars, or InformationField.INVALID
     */
    public int getPressure()
    {
        return mPressure;
    }

    /**
     * Radius of hurricane winds in nautical miles, or InformationField.INVALID
     */
    public int getHurricaneRadius()
    {
        return mHurricaneRadius;
    }

    /**
     * Radius of tropical storm winds in nautical miles, or InformationField.INVALID
     */
    public int getStormRadius()
    {
        return mStormRadius;
    }

    /**
     * Radius of whole gale winds in nautical miles, or InformationField.INVALID
     */
    public int getGaleRadius()
    {
        return mGaleRadius;
    }

    @Override
    public String toString()
    {
        StringJoiner joiner = new StringJoiner(" ");
        joiner.add(getType()).add("WIND:" + getSustainedWind() + " KTS");
        add(joiner, "GUST", mGust, "KTS");
        add(joiner, "PRESSURE", mPressure, "MB");
        add(joiner, "HURRICANE WIND RADIUS", mHurricaneRadius, "NM");
        add(joiner, "STORM WIND RADIUS", mStormRadius, "NM");
        add(joiner, "GALE WIND RADIUS", mGaleRadius, "NM");
        return joiner.toString();
    }

    private static void add(StringJoiner joiner, String label, int value, String units)
    {
        if(value != InformationField.INVALID)
        {
            joiner.add(label + ":" + value + " " + units);
        }
    }
}
