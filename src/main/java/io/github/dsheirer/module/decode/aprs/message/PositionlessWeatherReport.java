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
import io.github.dsheirer.module.decode.aprs.message.component.APRSTimestamp;
import io.github.dsheirer.module.decode.aprs.message.component.WeatherData;

/**
 * Weather report without a position, with a month, day, hour and minute timestamp.
 */
public class PositionlessWeatherReport extends APRSMessage
{
    private final APRSTimestamp mReportTime;
    private final WeatherData mWeather;

    /**
     * Constructs an instance
     */
    public PositionlessWeatherReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mReportTime = new APRSTimestamp(getInformation(), CONTENT_START, true);
        mWeather = new WeatherData(getInformation(), CONTENT_START + mReportTime.getLength());
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.POSITIONLESS_WEATHER;
    }

    /**
     * Time that the station reports for the weather
     */
    public APRSTimestamp getReportTime()
    {
        return mReportTime;
    }

    /**
     * Weather
     */
    public WeatherData getWeather()
    {
        return mWeather;
    }

    /**
     * Text that follows the weather, which identifies the software and the weather station type.
     */
    public String getComment()
    {
        return getInformation().getText(mWeather.getEnd());
    }

    @Override
    public String getDetails()
    {
        return ("TIME:" + mReportTime + " " + mWeather + " " + getComment()).trim();
    }
}
