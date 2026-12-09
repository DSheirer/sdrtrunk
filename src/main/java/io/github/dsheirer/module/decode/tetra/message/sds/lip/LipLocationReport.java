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


package io.github.dsheirer.module.decode.tetra.message.sds.lip;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.ISdsLocation;

/**
 * LIP location report: a short or long location report with the position of the reporting (or identified) terminal
 */
public abstract class LipLocationReport extends LipMessage implements ISdsLocation
{
    protected LipLocationReport(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Indicates if the report carries a usable position
     */
    public abstract boolean hasPosition();

    /**
     * Latitude in degrees, positive north of the equator
     */
    public abstract double getLatitude();

    /**
     * Longitude in degrees, positive east of the zero meridian
     */
    public abstract double getLongitude();

    /**
     * Horizontal speed in km/h, or null if not reported or not known
     */
    public abstract Double getSpeed();

    /**
     * Direction of travel in degrees clockwise from north, or null if not reported
     */
    public abstract Double getHeading();

    /**
     * Reason for sending the report, or null when the report carries user defined data instead
     */
    public abstract String getReasonForSending();

    /**
     * SSI of the terminal the report is about when the report identifies it, otherwise 0 (ie the sender)
     */
    public int getTerminalSsi()
    {
        return 0;
    }

    /**
     * Location summary for a decode event
     */
    public String getLocationSummary()
    {
        StringBuilder sb = new StringBuilder("LIP LOCATION");

        if(hasPosition())
        {
            sb.append(' ').append(LipValues.coordinate(getLatitude())).append(' ')
                .append(LipValues.coordinate(getLongitude()));
        }
        else
        {
            sb.append(" NOT AVAILABLE");
        }

        if(getSpeed() != null)
        {
            sb.append(" SPEED:").append(LipValues.format(getSpeed())).append(" KM/H");
        }

        if(getHeading() != null)
        {
            sb.append(" HEADING:").append(LipValues.format(getHeading()));
        }

        if(getReasonForSending() != null)
        {
            sb.append(" REASON:").append(getReasonForSending());
        }

        return sb.toString();
    }
}
