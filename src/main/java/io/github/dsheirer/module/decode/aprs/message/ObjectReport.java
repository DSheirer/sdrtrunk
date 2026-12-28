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
import io.github.dsheirer.module.decode.aprs.message.component.APRSTimestamp;

/**
 * Object report: the position of a named object that the source station reports.
 */
public class ObjectReport extends LocationReport
{
    private static final int NAME_LENGTH = 9;
    private static final IntField LIVE_OR_KILLED = IntField.length8(80);
    private static final int TIMESTAMP_START = 11;
    private final APRSTimestamp mReportTime;

    /**
     * Constructs an instance
     */
    public ObjectReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mReportTime = new APRSTimestamp(getInformation(), TIMESTAMP_START, false);
        parsePosition(TIMESTAMP_START + mReportTime.getLength());
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.OBJECT;
    }

    /**
     * Object name
     */
    public String getName()
    {
        return getInformation().getText(CONTENT_START, CONTENT_START + NAME_LENGTH);
    }

    /**
     * Indicates if the object is live (true), or killed (false) which removes it from the map
     */
    public boolean isLive()
    {
        return getInformation().getInt(LIVE_OR_KILLED, 0) == '*';
    }

    /**
     * Time that the station reports for the position
     */
    public APRSTimestamp getReportTime()
    {
        return mReportTime;
    }

    @Override
    public String getLocatedName()
    {
        return getName();
    }

    @Override
    public String getDetails()
    {
        return "NAME:" + getName() + (isLive() ? "" : " (KILLED)") + " TIME:" + mReportTime + " " + super.getDetails();
    }
}
