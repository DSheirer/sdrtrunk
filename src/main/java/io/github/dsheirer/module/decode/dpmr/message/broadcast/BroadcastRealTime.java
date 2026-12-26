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

package io.github.dsheirer.module.decode.dpmr.message.broadcast;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.CallTimer;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Broadcast announcement - real time (ANT = 3, clause 5.2.13.2.4): UTC date and time with the local time offset.
 */
public class BroadcastRealTime extends BroadcastAnnouncement
{
    private static final IntField MONTH = IntField.length4(8);
    private static final IntField DAY = IntField.length5(12);
    private static final IntField DAY_OF_WEEK = IntField.length3(17);
    private static final IntField HOURS = IntField.length5(20);
    private static final IntField MINUTES = IntField.length6(25);
    private static final IntField SECONDS = IntField.length6(31);
    private static final IntField LOCAL_OFFSET_HOURS = IntField.length5(37);
    private static final int LOCAL_OFFSET_HALF_HOUR = 42;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastRealTime(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_REAL_TIME;
    }

    /**
     * Formatted UTC date and time, with '--' for elements not broadcast.
     */
    public String getDateTime()
    {
        return format(getMessage().getInt(MONTH), 12) + "/" + format(getMessage().getInt(DAY), 31) + " " +
            CallTimer.getDayOfWeek(getMessage().getInt(DAY_OF_WEEK)) + " " + format(getMessage().getInt(HOURS), 23) +
            ":" + format(getMessage().getInt(MINUTES), 59) + ":" + format(getMessage().getInt(SECONDS), 59) + " UTC";
    }

    /**
     * Local time offset from UTC in minutes: (hours mod 24) plus 30 minutes when flagged.
     */
    public int getLocalOffsetMinutes()
    {
        return (getMessage().getInt(LOCAL_OFFSET_HOURS) % 24) * 60 + (getMessage().get(LOCAL_OFFSET_HALF_HOUR) ? 30 : 0);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" ").append(getDateTime()).append(" LOCAL OFFSET:")
            .append(getLocalOffsetMinutes() / 60).append(":").append(String.format("%02d", getLocalOffsetMinutes() % 60))
            .toString();
    }
}
