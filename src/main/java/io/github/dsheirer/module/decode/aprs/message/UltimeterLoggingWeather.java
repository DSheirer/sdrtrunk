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
import java.util.StringJoiner;

/**
 * Peet Brothers Ultimeter 2000 weather in data logging mode (!!)
 */
public class UltimeterLoggingWeather extends UltimeterWeather
{
    private static final IntField WIND_SPEED = value(0);
    private static final IntField WIND_DIRECTION = value(1);
    private static final IntField OUTDOOR_TEMPERATURE = value(2);
    private static final IntField TOTAL_RAIN = value(3);
    private static final IntField BAROMETER = value(4);
    private static final IntField INDOOR_TEMPERATURE = value(5);
    private static final IntField OUTDOOR_HUMIDITY = value(6);
    private static final IntField INDOOR_HUMIDITY = value(7);
    private static final IntField DAY_OF_YEAR = value(8);
    private static final IntField MINUTE_OF_DAY = value(9);
    private static final IntField TODAY_RAIN = value(10);
    private static final IntField WIND_SPEED_AVERAGE = value(11);

    /**
     * Constructs an instance
     */
    public UltimeterLoggingWeather(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp, 2);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.ULTIMETER_LOGGING_WEATHER;
    }

    @Override
    public int getWindDirection()
    {
        return getDirection(WIND_DIRECTION);
    }

    @Override
    public int getWindSpeed()
    {
        return getValue(WIND_SPEED_AVERAGE);
    }

    @Override
    public int getTemperature()
    {
        return getSignedValue(OUTDOOR_TEMPERATURE);
    }

    @Override
    public int getTotalRain()
    {
        return getValue(TOTAL_RAIN);
    }

    @Override
    public int getTodayRain()
    {
        return getValue(TODAY_RAIN);
    }

    @Override
    public int getPressure()
    {
        return getValue(BAROMETER);
    }

    @Override
    public int getHumidity()
    {
        return getValue(OUTDOOR_HUMIDITY);
    }

    /**
     * Instantaneous wind speed in tenths of a kilometer per hour
     */
    public int getWindSpeedInstantaneous()
    {
        return getValue(WIND_SPEED);
    }

    /**
     * Indoor temperature in tenths of a degree Fahrenheit
     */
    public int getIndoorTemperature()
    {
        return getSignedValue(INDOOR_TEMPERATURE);
    }

    /**
     * Indoor humidity in tenths of a percent
     */
    public int getIndoorHumidity()
    {
        return getValue(INDOOR_HUMIDITY);
    }

    /**
     * Day of the year.  The first day is zero.
     */
    public int getDayOfYear()
    {
        return getValue(DAY_OF_YEAR);
    }

    /**
     * Minute of the day
     */
    public int getMinuteOfDay()
    {
        return getValue(MINUTE_OF_DAY);
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = describe();
        add(joiner, "WIND NOW", getWindSpeedInstantaneous(), 1, "KPH");
        add(joiner, "INDOOR TEMP", getIndoorTemperature(), 1, "F");
        add(joiner, "INDOOR HUMIDITY", getIndoorHumidity(), 1, "%");
        return joiner.toString();
    }
}
