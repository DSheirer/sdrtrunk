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
import java.util.StringJoiner;

/**
 * Raw GPS recommended minimum navigation information (RMC): time, position, speed, course and date
 */
public class RawGPSNavigation extends RawGPSPosition
{
    private static final int TIME = 1;
    private static final int STATUS = 2;
    private static final int LATITUDE = 3;
    private static final int SPEED = 7;
    private static final int COURSE = 8;
    private static final int DATE = 9;

    /**
     * Constructs an instance
     */
    public RawGPSNavigation(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp, LATITUDE);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.NMEA_RMC;
    }

    @Override
    public boolean hasFix()
    {
        return getField(STATUS).equals("A");
    }

    @Override
    public double getCourse()
    {
        double course = getNumber(COURSE);
        return Double.isNaN(course) ? 0 : course;
    }

    @Override
    public double getSpeedKnots()
    {
        double speed = getNumber(SPEED);
        return Double.isNaN(speed) ? 0 : speed;
    }

    /**
     * Time and date (day month year) of the position
     */
    public String getFixTime()
    {
        return (getTime(TIME) + " " + getField(DATE)).trim();
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = describe();
        add(joiner, "TIME", getFixTime());
        add(joiner, "HDG", getField(COURSE));
        add(joiner, "SPD", getField(SPEED).isEmpty() ? "" : getField(SPEED) + " KTS");
        return joiner.toString();
    }
}
