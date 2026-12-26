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
 * Broadcast announcement - call timers (ANT = 0, clause 5.2.13.2.1): call timers with the date and time.
 */
public class BroadcastCallTimers extends BroadcastAnnouncement
{
    private static final IntField MS_TO_MS_TIMER = IntField.length6(8);
    private static final IntField EMERGENCY_TIMER = IntField.length6(14);
    private static final IntField DATA_TIMER = IntField.length6(20);
    private static final IntField LINE_TIMER = IntField.length6(26);
    private static final IntField MONTH = IntField.length4(32);
    private static final IntField DAY = IntField.length5(36);
    private static final IntField DAY_OF_WEEK = IntField.length3(41);
    private static final IntField HOURS = IntField.length5(44);
    private static final IntField MINUTES = IntField.length6(49);
    private static final IntField SECONDS = IntField.length6(55);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastCallTimers(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_CALL_TIMERS;
    }

    /**
     * MS to MS call timer token
     */
    public int getMSToMSTimer()
    {
        return getMessage().getInt(MS_TO_MS_TIMER);
    }

    /**
     * Emergency call timer token
     */
    public int getEmergencyTimer()
    {
        return getMessage().getInt(EMERGENCY_TIMER);
    }

    /**
     * Packet data call timer token
     */
    public int getDataTimer()
    {
        return getMessage().getInt(DATA_TIMER);
    }

    /**
     * Line connected call timer token
     */
    public int getLineTimer()
    {
        return getMessage().getInt(LINE_TIMER);
    }

    /**
     * Formatted date and time (month/day day-of-week hours:minutes:seconds), with '--' for elements not broadcast.
     */
    public String getDateTime()
    {
        return format(getMessage().getInt(MONTH), 12) + "/" + format(getMessage().getInt(DAY), 31) + " " +
            CallTimer.getDayOfWeek(getMessage().getInt(DAY_OF_WEEK)) + " " + format(getMessage().getInt(HOURS), 23) +
            ":" + format(getMessage().getInt(MINUTES), 59) + ":" + format(getMessage().getInt(SECONDS), 59);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" MS-MS:").append(CallTimer.format(getMSToMSTimer()))
            .append(" EMERGENCY:").append(CallTimer.format(getEmergencyTimer()))
            .append(" DATA:").append(CallTimer.format(getDataTimer()))
            .append(" LINE:").append(CallTimer.format(getLineTimer()))
            .append(" TIME:").append(getDateTime()).toString();
    }
}
