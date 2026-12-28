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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Message with a name, number, time, and text. Long text continues in the packets that follow.
 */
public class WorkOrderDetails extends WorkOrderDataPacket
{
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MMddyyyyHHmmss");
    private static final DateTimeFormatter TIME_DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int NAME_FIELD = 1;
    private static final int NUMBER_FIELD = 2;
    private static final int TEXT_FIELD = 4;

    WorkOrderDetails(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(header, message, offset);
    }

    /** Name of the crew or the sender. It isn't known which one this is. */
    public String getName()
    {
        return format(getFields()[NAME_FIELD]);
    }

    /** Number that follows the name */
    public String getNumber()
    {
        return format(getFields()[NUMBER_FIELD]);
    }

    /** Local time of the message, or null if the value isn't a valid time */
    public LocalDateTime getTime()
    {
        try
        {
            return LocalDateTime.parse(getFields()[DETAILS_TIME_FIELD], TIME);
        }
        catch(DateTimeParseException e)
        {
            return null;
        }
    }

    /** Text, or the first part of the text when the message is fragmented */
    public String getDetails()
    {
        return format(getFields()[TEXT_FIELD]);
    }

    @Override
    public String toString()
    {
        LocalDateTime time = getTime();
        return getStub() + " NAME:" + getName() + " NUMBER:" + getNumber() +
            " TIME:" + (time != null ? TIME_DISPLAY.format(time) : getFields()[DETAILS_TIME_FIELD]) +
            " TEXT:" + getDetails() + (isFragmented() ? " (CONTINUES)" : "");
    }
}
