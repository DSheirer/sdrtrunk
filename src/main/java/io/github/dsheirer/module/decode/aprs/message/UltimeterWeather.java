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
 * Base class for the Peet Brothers Ultimeter 2000 weather station formats, that have a sequence of values with four
 * hexadecimal characters each, where dashes indicate a value that isn't available.
 *
 * Values are in the units of the weather station.
 */
public abstract class UltimeterWeather extends APRSMessage
{
    public static final int UNAVAILABLE = InformationField.INVALID;
    private static final int VALUE_LENGTH = 4;
    private final int mValuesStart;

    /**
     * Constructs an instance
     * @param valuesStart octet of the first value
     */
    protected UltimeterWeather(BinaryMessage message, boolean valid, long timestamp, int valuesStart)
    {
        super(message, valid, timestamp);
        mValuesStart = valuesStart;
    }

    /**
     * Field for the value
     */
    protected static IntField value(int index)
    {
        return IntField.range(index * VALUE_LENGTH * 8, (index + 1) * VALUE_LENGTH * 8 - 1);
    }

    /**
     * Unsigned value or UNAVAILABLE
     */
    protected int getValue(IntField field)
    {
        return getInformation().getHexadecimal(field, mValuesStart);
    }

    /**
     * Signed (two's complement) value or UNAVAILABLE
     */
    protected int getSignedValue(IntField field)
    {
        int value = getValue(field);
        return value == UNAVAILABLE ? UNAVAILABLE : (short)value;
    }

    /**
     * Direction in degrees from a value of 0 - 255
     */
    protected int getDirection(IntField field)
    {
        int value = getValue(field);
        return value == UNAVAILABLE ? UNAVAILABLE : Math.round((value & 0xFF) * 360 / 256f) % 360;
    }

    /**
     * Wind direction in degrees
     */
    public abstract int getWindDirection();

    /**
     * Wind speed, average over one minute, in tenths of a kilometer per hour
     */
    public abstract int getWindSpeed();

    /**
     * Outdoor temperature in tenths of a degree Fahrenheit
     */
    public abstract int getTemperature();

    /**
     * Total rain in hundredths of an inch
     */
    public abstract int getTotalRain();

    /**
     * Rain today in hundredths of an inch
     */
    public abstract int getTodayRain();

    /**
     * Barometer in tenths of a millibar
     */
    public abstract int getPressure();

    /**
     * Outdoor humidity in tenths of a percent
     */
    public abstract int getHumidity();

    /**
     * Adds the value description to the joiner, when the value is available
     */
    protected static void add(StringJoiner joiner, String label, int value, int decimals, String units)
    {
        WeatherData.add(joiner, label, value, decimals, units);
    }

    /**
     * Describes the values that both formats have
     */
    protected StringJoiner describe()
    {
        StringJoiner joiner = new StringJoiner(" ");
        add(joiner, "WIND DIR", getWindDirection(), 0, "DEG");
        add(joiner, "WIND", getWindSpeed(), 1, "KPH");
        add(joiner, "TEMP", getTemperature(), 1, "F");
        add(joiner, "HUMIDITY", getHumidity(), 1, "%");
        add(joiner, "PRESSURE", getPressure(), 1, "MB");
        add(joiner, "RAIN TOTAL", getTotalRain(), 2, "IN");
        add(joiner, "RAIN TODAY", getTodayRain(), 2, "IN");
        return joiner;
    }
}
