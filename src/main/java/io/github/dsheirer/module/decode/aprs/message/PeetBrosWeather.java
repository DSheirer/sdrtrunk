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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.component.WeatherData;
import java.util.StringJoiner;

/**
 * Peet Brothers Ultimeter-II weather station, with the wind speed in kilometers per hour (#) or miles per hour (*).
 */
public class PeetBrosWeather extends APRSMessage
{
    public static final int UNAVAILABLE = InformationField.INVALID;
    private static final IntField WIND_DIRECTION = IntField.length8(8);
    private static final IntField WIND_SPEED = IntField.length16(16);
    private static final IntField TEMPERATURE = IntField.length16(32);
    private static final IntField TOTAL_RAIN = IntField.length32(48);
    private static final IntField TODAY_RAIN = IntField.length32(80);
    private static final int TEMPERATURE_DATUM = 56;

    /**
     * Constructs an instance
     */
    public PeetBrosWeather(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.PEET_BROS_WEATHER;
    }

    private int getValue(IntField field)
    {
        return getInformation().getHexadecimal(field, 0);
    }

    /**
     * Indicates if the wind speed is in kilometers per hour, or miles per hour
     */
    public boolean isMetric()
    {
        return getDataTypeIdentifier() == '#';
    }

    /**
     * Wind direction in tenths of a degree, or UNAVAILABLE
     */
    public int getWindDirection()
    {
        int value = getValue(WIND_DIRECTION);
        return value == UNAVAILABLE ? UNAVAILABLE : value * 225;
    }

    /**
     * Wind speed, or UNAVAILABLE.
     */
    public int getWindSpeed()
    {
        return getValue(WIND_SPEED);
    }

    /**
     * Temperature in degrees Fahrenheit, or UNAVAILABLE
     */
    public int getTemperature()
    {
        int value = getValue(TEMPERATURE);
        return value == UNAVAILABLE ? UNAVAILABLE : value - TEMPERATURE_DATUM;
    }

    /**
     * Total rain in hundredths of an inch, or UNAVAILABLE
     */
    public int getTotalRain()
    {
        return getValue(TOTAL_RAIN);
    }

    /**
     * Rain today in hundredths of an inch, or UNAVAILABLE
     */
    public int getTodayRain()
    {
        return getValue(TODAY_RAIN);
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");
        WeatherData.add(joiner, "WIND DIR", getWindDirection(), 1, "DEG");
        WeatherData.add(joiner, "WIND", getWindSpeed(), 0, isMetric() ? "KPH" : "MPH");
        WeatherData.add(joiner, "TEMP", getTemperature(), 0, "F");
        WeatherData.add(joiner, "RAIN TOTAL", getTotalRain(), 2, "IN");
        WeatherData.add(joiner, "RAIN TODAY", getTodayRain(), 2, "IN");
        return joiner.toString();
    }
}
