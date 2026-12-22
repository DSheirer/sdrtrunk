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
 * Weather data: a sequence of values that each start with an identifying character and have a fixed number of digits.  A
 * station sends periods or spaces instead of the digits for a value that it doesn't measure.
 */
public class WeatherData
{
    /**
     * Value for a measurement that isn't available
     */
    public static final int UNAVAILABLE = InformationField.INVALID;

    //Wind direction and speed when it's sent as a data extension: DDD/SSS
    private static final IntField EXTENSION_WIND_DIRECTION = IntField.length24(0);
    private static final IntField EXTENSION_SEPARATOR = IntField.length8(24);
    private static final IntField EXTENSION_WIND_SPEED = IntField.length24(32);
    //Values, relative to the identifying character
    private static final IntField IDENTIFIER = IntField.length8(0);
    private static final IntField VALUE_2 = IntField.length16(8);
    private static final IntField VALUE_3 = IntField.length24(8);
    private static final IntField VALUE_5_THOUSANDS = IntField.length16(8);
    private static final IntField VALUE_5_UNITS = IntField.length24(24);

    private final InformationField mInformation;
    private int mWindDirection = UNAVAILABLE;
    private int mWindSpeed = UNAVAILABLE;
    private int mGust = UNAVAILABLE;
    private int mTemperature = UNAVAILABLE;
    private int mRainHour = UNAVAILABLE;
    private int mRain24Hours = UNAVAILABLE;
    private int mRainMidnight = UNAVAILABLE;
    private int mRainCounter = UNAVAILABLE;
    private int mSnow = UNAVAILABLE;
    private int mHumidity = UNAVAILABLE;
    private int mPressure = UNAVAILABLE;
    private int mLuminosity = UNAVAILABLE;
    private int mEnd;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the weather data
     */
    public WeatherData(InformationField information, int start)
    {
        mInformation = information;
        mEnd = start;

        if(information.getInt(EXTENSION_SEPARATOR, start) == '/' && isValue(EXTENSION_WIND_DIRECTION, start) &&
            isValue(EXTENSION_WIND_SPEED, start))
        {
            mWindDirection = information.getDecimal(EXTENSION_WIND_DIRECTION, start);
            mWindSpeed = information.getDecimal(EXTENSION_WIND_SPEED, start);
            mEnd += DataExtension.LENGTH;
        }

        while(processValue())
        {
            //Each iteration consumes a value
        }
    }

    /**
     * Constructs an instance with the wind that is sent as the course and speed of a compressed position.
     */
    public WeatherData(InformationField information, int start, int windDirection, int windSpeed)
    {
        this(information, start);
        mWindDirection = windDirection;
        mWindSpeed = windSpeed;
    }

    /**
     * Indicates if the field has a value or has the periods or spaces that indicate that it's not available.
     */
    private boolean isValue(IntField field, int octet)
    {
        if(!mInformation.contains(field, octet))
        {
            return false;
        }

        if(mInformation.getSignedDecimal(field, octet) != UNAVAILABLE)
        {
            return true;
        }

        int first = mInformation.getOctet(octet + field.start() / 8);

        for(int x = octet + field.start() / 8; x <= octet + field.end() / 8; x++)
        {
            if(mInformation.getOctet(x) != first)
            {
                return false;
            }
        }

        return first == '.' || first == ' ' || first == '-';
    }

    /**
     * Processes the next value
     * @return false if the content isn't a weather value
     */
    private boolean processValue()
    {
        int identifier = mInformation.getInt(IDENTIFIER, mEnd);

        if(identifier == 'b')
        {
            if(!isValue(VALUE_5_THOUSANDS, mEnd) || !isValue(VALUE_5_UNITS, mEnd))
            {
                return false;
            }

            int thousands = mInformation.getDecimal(VALUE_5_THOUSANDS, mEnd);
            int units = mInformation.getDecimal(VALUE_5_UNITS, mEnd);
            mPressure = thousands == UNAVAILABLE || units == UNAVAILABLE ? UNAVAILABLE : thousands * 1000 + units;
            mEnd += 6;
            return true;
        }

        IntField field = identifier == 'h' ? VALUE_2 : VALUE_3;

        if(!isValue(field, mEnd))
        {
            return false;
        }

        int value = mInformation.getSignedDecimal(field, mEnd);

        switch(identifier)
        {
            case 'c' -> mWindDirection = value;
            case 's' ->
            {
                //Wind speed when it follows the wind direction, otherwise snowfall
                if(mInformation.is(mEnd - 4, 'c'))
                {
                    mWindSpeed = value;
                }
                else
                {
                    mSnow = value;
                }
            }
            case 'g' -> mGust = value;
            case 't' -> mTemperature = value;
            case 'r' -> mRainHour = value;
            case 'p' -> mRain24Hours = value;
            case 'P' -> mRainMidnight = value;
            case '#' -> mRainCounter = value;
            case 'h' -> mHumidity = value == 0 ? 100 : value;
            case 'L' -> mLuminosity = value;
            case 'l' -> mLuminosity = value == UNAVAILABLE ? UNAVAILABLE : value + 1000;
            default ->
            {
                return false;
            }
        }

        mEnd += 1 + field.width() / 8;
        return true;
    }

    /**
     * Octet that follows the weather data
     */
    public int getEnd()
    {
        return mEnd;
    }

    /**
     * Wind direction in degrees, or UNAVAILABLE
     */
    public int getWindDirection()
    {
        return mWindDirection;
    }

    /**
     * Sustained one minute wind speed in miles per hour, or UNAVAILABLE
     */
    public int getWindSpeed()
    {
        return mWindSpeed;
    }

    /**
     * Peak wind speed in the last five minutes in miles per hour, or UNAVAILABLE
     */
    public int getGust()
    {
        return mGust;
    }

    /**
     * Temperature in degrees Fahrenheit, or UNAVAILABLE
     */
    public int getTemperature()
    {
        return mTemperature;
    }

    /**
     * Rainfall in the last hour in hundredths of an inch, or UNAVAILABLE
     */
    public int getRainHour()
    {
        return mRainHour;
    }

    /**
     * Rainfall in the last 24 hours in hundredths of an inch, or UNAVAILABLE
     */
    public int getRain24Hours()
    {
        return mRain24Hours;
    }

    /**
     * Rainfall since midnight in hundredths of an inch, or UNAVAILABLE
     */
    public int getRainMidnight()
    {
        return mRainMidnight;
    }

    /**
     * Raw rain counter, or UNAVAILABLE
     */
    public int getRainCounter()
    {
        return mRainCounter;
    }

    /**
     * Snowfall in the last 24 hours in inches, or UNAVAILABLE
     */
    public int getSnow()
    {
        return mSnow;
    }

    /**
     * Relative humidity in percent, or UNAVAILABLE
     */
    public int getHumidity()
    {
        return mHumidity;
    }

    /**
     * Barometric pressure in tenths of a millibar, or UNAVAILABLE
     */
    public int getPressure()
    {
        return mPressure;
    }

    /**
     * Luminosity in watts per square meter, or UNAVAILABLE
     */
    public int getLuminosity()
    {
        return mLuminosity;
    }

    @Override
    public String toString()
    {
        StringJoiner joiner = new StringJoiner(" ");
        add(joiner, "TEMP", mTemperature, 0, "F");
        add(joiner, "HUMIDITY", mHumidity, 0, "%");
        add(joiner, "PRESSURE", mPressure, 1, "MB");
        add(joiner, "WIND", mWindSpeed, 0, "MPH");
        add(joiner, "FROM", mWindDirection, 0, "DEG");
        add(joiner, "GUST", mGust, 0, "MPH");
        add(joiner, "RAIN 1HR", mRainHour, 2, "IN");
        add(joiner, "RAIN 24HR", mRain24Hours, 2, "IN");
        add(joiner, "RAIN TODAY", mRainMidnight, 2, "IN");
        add(joiner, "RAIN COUNTER", mRainCounter, 0, "");
        add(joiner, "SNOW", mSnow, 0, "IN");
        add(joiner, "LUMINOSITY", mLuminosity, 0, "W/M2");
        return joiner.toString();
    }

    /**
     * Adds the value to the description when it's available.
     * @param joiner to add to
     * @param label for the value
     * @param value as transmitted, or UNAVAILABLE
     * @param decimals number of implied decimal places in the transmitted value
     * @param units of the value
     */
    public static void add(StringJoiner joiner, String label, int value, int decimals, String units)
    {
        if(value != UNAVAILABLE)
        {
            String formatted = decimals == 0 ? Integer.toString(value) :
                String.format("%." + decimals + "f", value / Math.pow(10, decimals));
            joiner.add(label + ":" + formatted + units);
        }
    }
}
