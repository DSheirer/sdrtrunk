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
 * Broadcast announcement - vote now (ANT = 1, clause 5.2.13.2.2): advises MS to assess another radio site.
 */
public class BroadcastVoteNow extends BroadcastAnnouncement
{
    private static final IntField RECEIVE_CHANNEL = IntField.length15(8);
    private static final int SEPARATION = 23;
    private static final IntField BAND = IntField.length4(24);
    private static final IntField SYSTEM_IDENTITY_CODE = IntField.length14(28);
    private static final IntField FRAMESETS = IntField.length3(42);
    private static final IntField TRANSMIT_CHANNEL = IntField.length15(45);
    private static final int INFILL_ACTION = 60;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastVoteNow(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_VOTE_NOW;
    }

    /**
     * MS receive frequency of the site to assess, in Hertz.
     */
    public long getReceiveFrequency()
    {
        return DPMRFrequency.getFrequency(getMessage().getInt(BAND), getMessage().get(SEPARATION),
            getMessage().getInt(RECEIVE_CHANNEL));
    }

    /**
     * MS transmit frequency of the site to assess, in Hertz.
     */
    public long getTransmitFrequency()
    {
        return DPMRFrequency.getFrequency(getMessage().getInt(BAND), getMessage().get(SEPARATION),
            getMessage().getInt(TRANSMIT_CHANNEL));
    }

    /**
     * System identity code of the site to assess
     */
    public int getSystemIdentityCode()
    {
        return getMessage().getInt(SYSTEM_IDENTITY_CODE);
    }

    /**
     * Number of framesets the BS allocates for the vote
     */
    public int getFramesets()
    {
        return getMessage().getInt(FRAMESETS);
    }

    /**
     * Indicates the vote now action for an infill radio site.
     */
    public boolean isInfillAction()
    {
        return getMessage().get(INFILL_ACTION);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" SYSTEM:").append(getSystemIdentityCode())
            .append(" RX:").append(getReceiveFrequency()).append(" TX:").append(getTransmitFrequency())
            .append(" FRAMESETS:").append(getFramesets()).append(isInfillAction() ? " INFILL" : "").toString();
    }
}
