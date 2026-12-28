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
 * Peet Brothers Ultimeter 2000 weather in packet mode ($ULTW)
 */
public class UltimeterPacketWeather extends UltimeterWeather
{
    private static final IntField WIND_GUST = value(0);
    private static final IntField WIND_DIRECTION = value(1);
    private static final IntField OUTDOOR_TEMPERATURE = value(2);
    private static final IntField TOTAL_RAIN = value(3);
    private static final IntField BAROMETER = value(4);
    private static final IntField BAROMETER_CHANGE = value(5);
    private static final IntField BAROMETER_CORRECTION_LSW = value(6);
    private static final IntField BAROMETER_CORRECTION_MSW = value(7);
    private static final IntField OUTDOOR_HUMIDITY = value(8);
    private static final IntField DAY_OF_YEAR = value(9);
    private static final IntField MINUTE_OF_DAY = value(10);
    private static final IntField TODAY_RAIN = value(11);
    private static final IntField WIND_SPEED_AVERAGE = value(12);

    /**
     * Constructs an instance
     */
    public UltimeterPacketWeather(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp, 5);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.ULTIMETER_PACKET_WEATHER;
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
     * Wind speed, peak over five minutes, in tenths of a kilometer per hour
     */
    public int getWindGust()
    {
        return getValue(WIND_GUST);
    }

    /**
     * Barometer change in tenths of a millibar
     */
    public int getPressureChange()
    {
        return getSignedValue(BAROMETER_CHANGE);
    }

    /**
     * Barometer correction factor: least significant word
     */
    public int getPressureCorrectionLSW()
    {
        return getValue(BAROMETER_CORRECTION_LSW);
    }

    /**
     * Barometer correction factor: most significant word
     */
    public int getPressureCorrectionMSW()
    {
        return getValue(BAROMETER_CORRECTION_MSW);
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
        add(joiner, "GUST", getWindGust(), 1, "KPH");
        add(joiner, "PRESSURE CHANGE", getPressureChange(), 1, "MB");
        return joiner.toString();
    }
}
