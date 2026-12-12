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
 * Broadcast Aloha (B_ALOHA, MT = 11 with MI_TYPE = 0, clause 5.2.13.1): Mode 3 beacon invitation for random access, with
 * the system identity code.
 */
public class BroadcastAloha extends BroadcastMessage
{
    private static final IntField ADDRESS = IntField.length24(4);
    private static final IntField SYSTEM_IDENTITY_CODE = IntField.length14(28);
    private static final int INFILL = 51;
    private static final IntField MASK = IntField.length5(52);
    private static final IntField RANDOM_WAIT = IntField.length4(57);
    private static final IntField SERVICE_FUNCTION = IntField.length2(64);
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
    public BroadcastAloha(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_ALOHA;
    }

    /**
     * MS address (with the mask) that the aloha addresses, or DUMMYI for all.
     */
    public int getAddress()
    {
        return getMessage().getInt(ADDRESS);
    }

    /**
     * System identity code (14 bits)
     */
    public int getSystemIdentityCode()
    {
        return getMessage().getInt(SYSTEM_IDENTITY_CODE);
    }

    /**
     * Indicates an infill radio site.
     */
    public boolean isInfill()
    {
        return getMessage().get(INFILL);
    }

    /**
     * Aloha address mask (0 - 24)
     */
    public int getMask()
    {
        return getMessage().getInt(MASK);
    }

    /**
     * Random access wait (NRAND_WAIT) field value
     */
    public int getRandomWait()
    {
        return getMessage().getInt(RANDOM_WAIT);
    }

    /**
     * Service function: the services that random access is invited for.
     */
    public String getServiceFunction()
    {
        return switch(getMessage().getInt(SERVICE_FUNCTION))
        {
            case 0 -> "ALL SERVICES";
            case 1 -> "PAYLOAD CHANNEL SERVICES+REGISTRATION";
            case 2 -> "NON-PAYLOAD SERVICES+REGISTRATION";
            default -> "REGISTRATION ONLY";
        };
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

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" SYSTEM:").append(getSystemIdentityCode());

        if(getAddress() != DPMRAddress.DUMMYI)
        {
            sb.append(" ADDRESS:").append(DPMRAddress.format(getAddress())).append(" MASK:").append(getMask());
        }

        sb.append(" RANDOM ACCESS:").append(getServiceFunction());
        sb.append(" BACKOFF:").append(getBackoff());
        sb.append(isNetworkConnected() ? " NETWORK CONNECTED" : " SITE ISOLATED");

        if(isRegistrationRequired())
        {
            sb.append(" REGISTRATION REQUIRED");
        }

        if(isInfill())
        {
            sb.append(" INFILL SITE");
        }

        return sb.toString();
    }
}
