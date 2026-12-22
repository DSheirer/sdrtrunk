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

/**
 * Raw GPS velocity and track (VTG): course and speed.  Early receivers don't send the unit fields.
 */
public class RawGPSVelocity extends RawGPS
{
    private static final int COURSE = 1;
    private static final int UNIT = 2;
    private static final int SPEED = 5;
    private static final int SPEED_WITHOUT_UNITS = 3;

    /**
     * Constructs an instance
     */
    public RawGPSVelocity(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.NMEA_VTG;
    }

    /**
     * Course in degrees true, or NaN
     */
    public double getCourse()
    {
        return getNumber(COURSE);
    }

    /**
     * Speed in knots, or NaN
     */
    public double getSpeedKnots()
    {
        return getNumber(getField(UNIT).equals("T") ? SPEED : SPEED_WITHOUT_UNITS);
    }

    @Override
    public String getDetails()
    {
        return (isChecksumValid() ? "" : "CHECKSUM ERROR ") + "HDG:" + getCourse() + " SPD:" + getSpeedKnots() + " KTS";
    }
}
