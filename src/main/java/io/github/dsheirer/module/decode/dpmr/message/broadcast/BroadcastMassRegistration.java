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
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Broadcast announcement - mass registration (ANT = 2, clause 5.2.13.2.3).
 */
public class BroadcastMassRegistration extends BroadcastAnnouncement
{
    private static final IntField ADDRESS = IntField.length24(8);
    private static final IntField MASK = IntField.length5(52);
    private static final IntField REGISTRATION_WINDOW = IntField.length4(57);
    private static final String[] WINDOWS = {"CANCEL", "0.5s", "1s", "2s", "5s", "10s", "20s", "30s", "100s", "300s",
        "1000s", "3000s", "10000s", "30000s", "100000s", "200000s"};

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastMassRegistration(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_MASS_REGISTRATION;
    }

    /**
     * MS address (with the mask) to register, or DUMMYI for all
     */
    public int getAddress()
    {
        return getMessage().getInt(ADDRESS);
    }

    /**
     * Aloha mask (0 - 24)
     */
    public int getMask()
    {
        return getMessage().getInt(MASK);
    }

    /**
     * Registration window
     */
    public String getRegistrationWindow()
    {
        return WINDOWS[getMessage().getInt(REGISTRATION_WINDOW)];
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" ADDRESS:").append(DPMRAddress.format(getAddress()))
            .append(" MASK:").append(getMask()).append(" WINDOW:").append(getRegistrationWindow()).toString();
    }
}
