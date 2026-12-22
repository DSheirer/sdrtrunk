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

/**
 * Position report with a timestamp, for a station with (@) or without (/) APRS messaging.
 */
public class TimestampedPositionReport extends LocationReport
{
    private final APRSTimestamp mReportTime;

    /**
     * Constructs an instance
     */
    public TimestampedPositionReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mReportTime = new APRSTimestamp(getInformation(), CONTENT_START, false);
        parsePosition(CONTENT_START + mReportTime.getLength());
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.POSITION_TIMESTAMP;
    }

    /**
     * Time that the station reports for the position
     */
    public APRSTimestamp getReportTime()
    {
        return mReportTime;
    }

    /**
     * Indicates if the station is capable of APRS messaging
     */
    public boolean isMessagingCapable()
    {
        return getDataTypeIdentifier() == '@';
    }

    @Override
    public String getDetails()
    {
        return "TIME:" + mReportTime + " " + super.getDetails();
    }
}
