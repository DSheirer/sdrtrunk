/*
 * *****************************************************************************
 *  Copyright (C) 2014-2020 Dennis Sheirer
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

package io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.announcement;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dmr.message.CACH;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

/**
 * DMR Tier III - Broadcast Local Time
 */
public class LocalTime extends Announcement
{
    //Broadcast Parameters 1: 21-34
    private static final int[] DAY = new int[]{21, 22, 23, 24, 25};
    private static final int[] MONTH = new int[]{26, 27, 28, 29};
    private static final int[] UTC_OFFSET = new int[]{30, 31, 32, 33};
    private static final int UTC_OFFSET_SIGN = 34;
    private static final int UTC_OFFSET_NOT_BROADCAST = 15;

    //Broadcast Parameters 2: 56-79
    private static final int[] HOUR = new int[]{56, 57, 58, 59, 60};
    private static final int[] MINUTE = new int[]{61, 62, 63, 64, 65, 66};
    private static final int[] SECOND = new int[]{67, 68, 69, 70, 71, 72};
    private static final int[] DAY_OF_WEEK = new int[]{73, 74, 75};
    private static final int[] UTC_OFFSET_FRACTION = new int[]{76, 77};
    private static final int[] RESERVED = new int[]{78, 79};

    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     *
     * @param syncPattern for the CSBK
     * @param message bits
     * @param cach for the DMR burst
     * @param slotType for this message
     * @param timestamp
     * @param timeslot
     */
    public LocalTime(DMRSyncPattern syncPattern, CorrectedBinaryMessage message, CACH cach, SlotType slotType, long timestamp, int timeslot)
    {
        super(syncPattern, message, cach, slotType, timestamp, timeslot);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        sb.append("CC:").append(getSlotType().getColorCode());
        sb.append(" LOCAL TIME:").append(new Date(getLocalTime()).toString());

        sb.append(" ").append(getSystemIdentityCode().getModel());
        sb.append(" NETWORK:").append(getSystemIdentityCode().getNetwork());
        sb.append(" SITE:").append(getSystemIdentityCode().getSite());

        return sb.toString();
    }

    /**
     * Broadcast month, 1 (January) to 12 (December), or 0 when the month is not broadcast.
     */
    public int getMonth()
    {
        return getMessage().getInt(MONTH);
    }

    /**
     * Broadcast day of the month, 1 to 31, or 0 when the date is not broadcast.
     */
    public int getDay()
    {
        return getMessage().getInt(DAY);
    }

    /**
     * Indicates if the UTC offset is broadcast.
     */
    public boolean hasUTCOffset()
    {
        return getMessage().getInt(UTC_OFFSET) != UTC_OFFSET_NOT_BROADCAST;
    }

    /**
     * Signed offset of the broadcast local time from UTC, in minutes, or 0 when the offset is not broadcast.  Local
     * time that leads UTC has a positive offset.
     */
    public int getUTCOffsetMinutes()
    {
        if(!hasUTCOffset())
        {
            return 0;
        }

        int minutes = getMessage().getInt(UTC_OFFSET) * 60 + getMessage().getInt(UTC_OFFSET_FRACTION) * 15;
        return getMessage().get(UTC_OFFSET_SIGN) ? -minutes : minutes;
    }

    /**
     * Broadcast time, converted to UTC with the broadcast UTC offset.  The current date is used for a month or day
     * that isn't broadcast and the current year is always used.
     * @return time in milliseconds since the epoch
     */
    public long getLocalTime()
    {
        Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        calendar.setTimeInMillis(System.currentTimeMillis());
        int year = calendar.get(Calendar.YEAR);
        int month = getMonth() == 0 ? calendar.get(Calendar.MONTH) : getMonth() - 1; //Calendar months are 0-based
        int day = getDay() == 0 ? calendar.get(Calendar.DAY_OF_MONTH) : getDay();
        int hour = getMessage().getInt(HOUR);
        int minute = getMessage().getInt(MINUTE);
        int second = getMessage().getInt(SECOND);
        calendar.clear();
        calendar.set(year, month, day, hour, minute, second);
        calendar.add(Calendar.MINUTE, -getUTCOffsetMinutes());
        return calendar.getTimeInMillis();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getSystemIdentityCode().getNetwork());
            mIdentifiers.add(getSystemIdentityCode().getSite());
        }

        return mIdentifiers;
    }
}
