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
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Broadcast announcement (MT = 11 with MI_TYPE = 1, clause 5.2.13.2).  Subclasses parse the announcement parameters
 * (ANNS) for each announcement type (ANT); this class covers the reserved announcement types.
 */
public class BroadcastAnnouncement extends BroadcastMessage
{
    public static final int ANNOUNCEMENT_CALL_TIMERS = 0;
    public static final int ANNOUNCEMENT_VOTE_NOW = 1;
    public static final int ANNOUNCEMENT_MASS_REGISTRATION = 2;
    public static final int ANNOUNCEMENT_REAL_TIME = 3;
    private static final IntField ANNOUNCEMENT_TYPE = IntField.length4(4);
    private static final IntField BACKOFF = IntField.length4(66);
    private static final int ACTIVE = 70;
    private static final int REGISTRATION_REQUIRED = 71;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastAnnouncement(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    /**
     * Announcement type (ANT) field value from the message.
     */
    public static int getAnnouncementType(CorrectedBinaryMessage message)
    {
        return message.getInt(ANNOUNCEMENT_TYPE);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_ANNOUNCEMENT;
    }

    /**
     * Announcement type (ANT)
     */
    public int getAnnouncementType()
    {
        return getAnnouncementType(getMessage());
    }

    /**
     * Backoff field value
     */
    public int getBackoff()
    {
        return getMessage().getInt(BACKOFF);
    }

    /**
     * Indicates if the radio site is connected to the network.
     */
    public boolean isNetworkConnected()
    {
        return getMessage().get(ACTIVE);
    }

    /**
     * Indicates if MS registration is required.
     */
    public boolean isRegistrationRequired()
    {
        return getMessage().get(REGISTRATION_REQUIRED);
    }

    /**
     * Formats a date/time element, or '--' when it isn't broadcast (out of range).
     */
    protected static String format(int value, int maximum)
    {
        return value > maximum ? "--" : String.format("%02d", value);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" TYPE:").append(getAnnouncementType()).append(" ")
            .append(getMessage().toHexString()).toString();
    }
}
