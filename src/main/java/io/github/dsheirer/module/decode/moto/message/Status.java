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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Status, emergency alarm or dynamic regroup acknowledgement that a radio sent.  Two words: the radio, then command
 * 0x30D with the talkgroup and an opcode.
 */
public class Status extends UnitTalkgroupMessage
{
    private static final int STATUS_COUNT = 8;
    private static final int OPCODE_EMERGENCY_ALARM = 0x8;
    private static final int OPCODE_DYNAMIC_REGROUP_ACKNOWLEDGE = 0xA;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio
     * @param second word, with the talkgroup and opcode
     */
    public Status(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.STATUS;
    }

    /**
     * Opcode: 0 to 7 for status 1 to 8, 8 for an emergency alarm and 10 for a dynamic regroup acknowledgement.
     */
    public int getOpcode()
    {
        return getValue();
    }

    /**
     * Indicates if this message is an emergency alarm.
     */
    public boolean isEmergencyAlarm()
    {
        return getOpcode() == OPCODE_EMERGENCY_ALARM;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getUnitTalkgroupBuilder();
        int opcode = getOpcode();

        if(opcode < STATUS_COUNT)
        {
            sb.append(" STATUS:").append(opcode + 1);
        }
        else if(isEmergencyAlarm())
        {
            sb.append(" EMERGENCY ALARM");
        }
        else if(opcode == OPCODE_DYNAMIC_REGROUP_ACKNOWLEDGE)
        {
            sb.append(" DYNAMIC REGROUP ACKNOWLEDGE");
        }
        else
        {
            sb.append(" OPCODE:").append(opcode);
        }

        return sb.toString();
    }
}
