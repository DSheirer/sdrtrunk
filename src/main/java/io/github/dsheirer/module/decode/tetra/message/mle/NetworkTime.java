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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * TETRA network time element (EN 300 392-2 clause 18.5.24): UTC time in two second units from the start of the year,
 * local time offset in 15 minute steps and the year since 2000
 */
public record NetworkTime(int utcTime, boolean offsetNegative, int offset, int year)
{
    public static final int LENGTH = 48;
    private static final IntField UTC_TIME = IntField.range(0, 23);
    private static final int OFFSET_SIGN = 24;
    private static final IntField OFFSET = IntField.range(25, 30);
    private static final IntField YEAR = IntField.range(31, 36);

    public static NetworkTime parse(CorrectedBinaryMessage message, int start)
    {
        return new NetworkTime(message.getInt(UTC_TIME, start), message.get(start + OFFSET_SIGN),
            message.getInt(OFFSET, start), message.getInt(YEAR, start));
    }

    public boolean isValid()
    {
        return utcTime < 0xF142FF && year < 0x3F;
    }

    /**
     * UTC date and time, or null if invalid
     */
    public LocalDateTime getUtc()
    {
        return isValid() ? LocalDateTime.of(2000 + year, 1, 1, 0, 0).plusSeconds(utcTime * 2L) : null;
    }

    @Override
    public String toString()
    {
        if(!isValid())
        {
            return "NETWORK TIME:INVALID";
        }

        int minutes = offset * 15 * (offsetNegative ? -1 : 1);
        String zone = offset <= 56 ? ZoneOffset.ofTotalSeconds(minutes * 60).getId() : "?";
        return "NETWORK TIME:" + getUtc() + " UTC LOCAL OFFSET:" + zone;
    }
}
