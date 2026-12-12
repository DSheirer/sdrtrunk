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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * B_RAND random access service request (MT = 12 on a beacon uplink, clause 5.2.14.2).
 */
public class RandomAccessRequest extends HeaderMessage
{
    private static final IntField COMMUNICATION_MODE_FIELD = IntField.length3(52);
    private static final int LONG = 68;
    private static final int COMPLEMENTARY = 69;
    private static final int PRIORITY = 70;
    private static final int BROADCAST = 71;
    private static final IntField SHORT_DATA_COUNT = IntField.length2(64);
    private static final IntField COMPLEMENTARY_DATA_COUNT = IntField.length2(66);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public RandomAccessRequest(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.RANDOM_ACCESS_REQUEST;
    }

    /**
     * Requested or supported service: the communications mode, or the MI_TYPE service when M = 6.
     */
    public String getService()
    {
        if(getCommunicationMode() == CommunicationMode.MESSAGE_INFORMATION_SERVICE)
        {
            return switch(getMessageInformationType())
            {
                case 0 -> "SHORT DATA";
                case 1 -> "STATUS";
                case 2 -> "DATA POLLING";
                case 3 -> "CALL DIVERSION";
                case 4 -> "COMPLEMENTARY DATA";
                case 5 -> "REGISTRATION";
                case 6 -> "DYNAMIC REGROUP";
                default -> "POWERSAVE";
            };
        }
        else if(getMessage().getInt(COMMUNICATION_MODE_FIELD) == 7)
        {
            return "CANCEL CALL";
        }

        return getCommunicationMode().toString();
    }

    /**
     * Indicates if this message is for the status service (M = 6 and MI_TYPE = 1).
     */
    public boolean isStatusService()
    {
        return getCommunicationMode() == CommunicationMode.MESSAGE_INFORMATION_SERVICE && getMessageInformationType() == 1;
    }

    /**
     * Indicates if the dialled string is long (17 to 32 digits) or the IP address is IPV6.
     */
    public boolean isLong()
    {
        return getMessage().get(LONG);
    }

    /**
     * Indicates if complementary data is requested for the call.
     */
    public boolean isComplementaryData()
    {
        return getMessage().get(COMPLEMENTARY);
    }

    /**
     * Indicates a high priority call.
     */
    public boolean isPriority()
    {
        return getMessage().get(PRIORITY);
    }

    /**
     * Indicates a broadcast call.
     */
    public boolean isBroadcast()
    {
        return getMessage().get(BROADCAST);
    }

    /**
     * Number of Appended_Data frames required for the short data (UAD1 + 1).
     */
    public int getShortDataCount()
    {
        return getMessage().getInt(SHORT_DATA_COUNT) + 1;
    }

    /**
     * Number of Appended_Data frames required for the complementary data (UAD2 + 1).
     */
    public int getComplementaryDataCount()
    {
        return getMessage().getInt(COMPLEMENTARY_DATA_COUNT) + 1;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        sb.append(" SERVICE:").append(getService());

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        if(isPriority())
        {
            sb.append(" PRIORITY");
        }

        if(isBroadcast())
        {
            sb.append(" BROADCAST");
        }

        return sb.toString();
    }
}
