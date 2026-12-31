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

package io.github.dsheirer.module.decode.p25.phase2.message.datch;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Motorola TDMA data channel (DATCH) inbound schedule.  Transmitted in the first two timeslots of each superframe.
 *
 * Reserves each of the 12 inbound timeslots of a superframe for a radio, by the temporary handle that is assigned to the
 * radio in the MotorolaTDMADataHandleAssignment message, and tells which of the inbound timeslots in earlier schedules
 * were received.  Both messages in the superframe carry the same reservations.  Timeslots that weren't received are
 * reserved again, for up to three attempts.
 *
 * Identified from Victoria Radio Network (VRN) recordings.  The final octet was always 0x68 and its meaning isn't known.
 */
public class DatchInboundSchedule extends DatchMessage
{
    /**
     * Number of inbound timeslots in the schedule.
     */
    public static final int TIMESLOT_COUNT = 12;
    /**
     * Number of received indicators.
     */
    public static final int RECEIVED_COUNT = 24;
    /**
     * Handle value for a timeslot that isn't reserved.
     */
    public static final int HANDLE_NOT_RESERVED = 0xCE;
    private static final int OCTET_LENGTH = 8;
    private static final IntField HANDLE = IntField.length8(8);
    private static final int RECEIVED = 104;
    private static final IntField UNKNOWN = IntField.length8(128);

    /**
     * Constructs an instance
     * @param message with 136 information bits and a 16-bit CRC
     * @param timeslot for the message
     * @param timestamp of the message
     */
    public DatchInboundSchedule(CorrectedBinaryMessage message, int timeslot, long timestamp)
    {
        super(message, timeslot, timestamp);
    }

    /**
     * Handle that the inbound timeslot is reserved for.
     * @param index of the inbound timeslot, 0-11
     * @return handle or HANDLE_NOT_RESERVED
     */
    public int getHandle(int index)
    {
        if(index < 0 || index >= TIMESLOT_COUNT)
        {
            throw new IllegalArgumentException("Inbound timeslot index must be 0-11: " + index);
        }

        return getMessage().getInt(HANDLE, index * OCTET_LENGTH);
    }

    /**
     * Indicates if the inbound timeslot is reserved for a radio.
     * @param index of the inbound timeslot, 0-11
     */
    public boolean isReserved(int index)
    {
        return getHandle(index) != HANDLE_NOT_RESERVED;
    }

    /**
     * Indicates if an earlier inbound timeslot was received.  The indicators are for 24 consecutive inbound timeslots,
     * oldest first, and they advance by one timeslot for each outbound timeslot.  Counting timeslots from the start of
     * the superframe that carries a schedule, index i in the message sent in timeslot t is for the schedule entry at
     * t + i - 35.  An inbound timeslot that isn't reserved is always indicated as not received.
     * @param index of the indicator, 0-23
     */
    public boolean isReceived(int index)
    {
        if(index < 0 || index >= RECEIVED_COUNT)
        {
            throw new IllegalArgumentException("Received indicator index must be 0-23: " + index);
        }

        return getMessage().get(RECEIVED + index);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("TS").append(getTimeslot()).append(" DATCH-S INBOUND SCHEDULE HANDLES:");

        for(int x = 0; x < TIMESLOT_COUNT; x++)
        {
            sb.append(x > 0 ? " " : "");
            sb.append(isReserved(x) ? String.format("%02X", getHandle(x)) : "--");
        }

        sb.append(" RECEIVED:");

        for(int x = 0; x < RECEIVED_COUNT; x++)
        {
            sb.append(isReceived(x) ? "1" : "0");
        }

        sb.append(" UNK:").append(String.format("%02X", getMessage().getInt(UNKNOWN)));
        return sb.toString();
    }
}
