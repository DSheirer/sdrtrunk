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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * System date and time.  Two words: the date in the address of the first and, with command 0x322, the day of the week
 * and time in the address of the second.
 */
public class DateTime extends MotorolaTypeIIMessage
{
    private static final int YEAR_SHIFT = 9;
    private static final int YEAR_BASE = 2000;
    private static final int MONTH_MASK = 0x1E0;
    private static final int MONTH_SHIFT = 5;
    private static final int DAY_MASK = 0x1F;
    private static final int DAY_OF_WEEK_SHIFT = 13;
    private static final int HOUR_MASK = 0x1F00;
    private static final int HOUR_SHIFT = 8;
    private static final int MINUTE_MASK = 0xFF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the date
     * @param second word, with the time
     */
    public DateTime(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.DATE_TIME;
    }

    /**
     * Year, for example 2026
     */
    public int getYear()
    {
        return (getWord(0).getAddress() >> YEAR_SHIFT) + YEAR_BASE;
    }

    /**
     * Month of the year, 1 to 12
     */
    public int getMonth()
    {
        return (getWord(0).getAddress() & MONTH_MASK) >> MONTH_SHIFT;
    }

    /**
     * Day of the month, 1 to 31
     */
    public int getDay()
    {
        return getWord(0).getAddress() & DAY_MASK;
    }

    /**
     * Day of the week, where 0 is Sunday and 6 is Saturday
     */
    public int getDayOfWeek()
    {
        return getWord(1).getAddress() >> DAY_OF_WEEK_SHIFT;
    }

    /**
     * Hour of the day, 0 to 23
     */
    public int getHour()
    {
        return (getWord(1).getAddress() & HOUR_MASK) >> HOUR_SHIFT;
    }

    /**
     * Minute of the hour, 0 to 59
     */
    public int getMinute()
    {
        return getWord(1).getAddress() & MINUTE_MASK;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(String.format(" %04d-%02d-%02d %02d:%02d", getYear(), getMonth(), getDay(),
            getHour(), getMinute())).toString();
    }
}
