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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * ACCESS-DEFINE broadcast PDU: random access parameters for an access code
 */
public class MacAccessDefine extends MacMessage
{
    private static final int ASSIGNED_CHANNEL = 4;
    private static final IntField ACCESS_CODE = IntField.range(5, 6);
    private static final IntField IMMEDIATE = IntField.range(7, 10);
    private static final IntField WAITING_TIME = IntField.range(11, 14);
    private static final IntField RANDOM_ACCESS_TRANSMISSIONS = IntField.range(15, 18);
    private static final IntField FRAME_LENGTH_FACTOR = IntField.range(19, 19);
    private static final IntField TIMESLOT_POINTER = IntField.range(20, 23);
    private static final IntField MINIMUM_PDU_PRIORITY = IntField.range(24, 26);
    private static final IntField OPTIONAL_FIELD_FLAG = IntField.range(27, 28);
    private static final IntField SUBSCRIBER_CLASS = IntField.range(29, 44);
    private static final IntField GSSI = IntField.range(29, 52);

    public MacAccessDefine(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public boolean isForAssignedChannel()
    {
        return getMessage().get(ASSIGNED_CHANNEL);
    }

    public int getAccessCode()
    {
        return getInt(ACCESS_CODE);
    }

    public int getImmediate()
    {
        return getInt(IMMEDIATE);
    }

    public int getWaitingTime()
    {
        return getInt(WAITING_TIME);
    }

    public int getRandomAccessTransmissions()
    {
        return getInt(RANDOM_ACCESS_TRANSMISSIONS);
    }

    public int getFrameLengthFactor()
    {
        return getInt(FRAME_LENGTH_FACTOR);
    }

    public int getTimeslotPointer()
    {
        return getInt(TIMESLOT_POINTER);
    }

    public int getMinimumPduPriority()
    {
        return getInt(MINIMUM_PDU_PRIORITY);
    }

    /**
     * Subscriber class bitmap, or -1
     */
    public int getSubscriberClass()
    {
        return getInt(OPTIONAL_FIELD_FLAG) == 1 ? getInt(SUBSCRIBER_CLASS) : -1;
    }

    /**
     * Group SSI, or -1
     */
    public int getGssi()
    {
        return getInt(OPTIONAL_FIELD_FLAG) == 2 ? getInt(GSSI) : -1;
    }

    @Override
    public int getPduLength()
    {
        //PDU is octet bounded: 32 bits with no optional field, plus the optional field
        return Math.min(32 + (getInt(OPTIONAL_FIELD_FLAG) == 1 ? 16 : (getInt(OPTIONAL_FIELD_FLAG) == 2 ? 24 : 0)),
            length());
    }

    @Override
    public String getPduName()
    {
        return "ACCESS-DEFINE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" ACCESS CODE:").append((char)('A' + getAccessCode())).append(" IMM:").append(getImmediate())
            .append(" WT:").append(getWaitingTime()).append(" NU:").append(getRandomAccessTransmissions());

        if(getGssi() >= 0)
        {
            sb.append(" GSSI:").append(getGssi());
        }
    }
}
