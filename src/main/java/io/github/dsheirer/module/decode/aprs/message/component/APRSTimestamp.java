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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Time that a station reports for its position, object, status or weather.  There are four formats: day, hours and
 * minutes in UTC (z) or local time (/), hours, minutes and seconds in UTC (h), and month, day, hours and minutes in UTC
 * (eight digits).
 */
public class APRSTimestamp
{
    private static final int LENGTH = 7;
    private static final int MONTH_FORMAT_LENGTH = 8;
    private static final IntField FIELD_1 = IntField.length16(0);
    private static final IntField FIELD_2 = IntField.length16(16);
    private static final IntField FIELD_3 = IntField.length16(32);
    private static final IntField FORMAT = IntField.length8(48);
    private static final IntField FIELD_4 = IntField.length16(48);

    private final InformationField mInformation;
    private final int mStart;
    private final boolean mMonthFormat;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the timestamp
     * @param monthFormat true for the eight digit month, day, hours and minutes format
     */
    public APRSTimestamp(InformationField information, int start, boolean monthFormat)
    {
        mInformation = information;
        mStart = start;
        mMonthFormat = monthFormat;
    }

    /**
     * Length of the timestamp in octets
     */
    public int getLength()
    {
        return mMonthFormat ? MONTH_FORMAT_LENGTH : LENGTH;
    }

    private int get(IntField field)
    {
        return mInformation.getDecimal(field, mStart);
    }

    private static boolean isInRange(int value, int minimum, int maximum)
    {
        return value >= minimum && value <= maximum;
    }

    /**
     * Indicates if the format and the values are valid
     */
    public boolean isValid()
    {
        if(mMonthFormat)
        {
            return isInRange(get(FIELD_1), 1, 12) && isInRange(get(FIELD_2), 1, 31) && isInRange(get(FIELD_3), 0, 23) &&
                isInRange(get(FIELD_4), 0, 59);
        }

        return switch(mInformation.getInt(FORMAT, mStart))
        {
            case 'z', '/' -> isInRange(get(FIELD_1), 1, 31) && isInRange(get(FIELD_2), 0, 23) &&
                isInRange(get(FIELD_3), 0, 59);
            case 'h' -> isInRange(get(FIELD_1), 0, 23) && isInRange(get(FIELD_2), 0, 59) &&
                isInRange(get(FIELD_3), 0, 59);
            default -> false;
        };
    }

    @Override
    public String toString()
    {
        if(!isValid())
        {
            return "NOT SET";
        }

        if(mMonthFormat)
        {
            return String.format("MONTH %02d DAY %02d %02d:%02dZ", get(FIELD_1), get(FIELD_2), get(FIELD_3), get(FIELD_4));
        }

        return switch(mInformation.getInt(FORMAT, mStart))
        {
            case 'h' -> String.format("%02d:%02d:%02dZ", get(FIELD_1), get(FIELD_2), get(FIELD_3));
            case 'z' -> String.format("DAY %02d %02d:%02dZ", get(FIELD_1), get(FIELD_2), get(FIELD_3));
            default -> String.format("DAY %02d %02d:%02d LOCAL", get(FIELD_1), get(FIELD_2), get(FIELD_3));
        };
    }
}
