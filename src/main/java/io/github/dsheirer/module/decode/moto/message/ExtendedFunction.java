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
 * Extended function that has no message class of its own.  Two words: a radio or talkgroup, then command 0x30B with
 * the extended function opcode in the address.  The group flag of the second word indicates a function for a
 * talkgroup.
 */
public class ExtendedFunction extends MotorolaTypeIIMessage
{
    private static final int DENIED_MASK = 0xFC00;
    private static final int DENIED = 0x2C00;
    private static final int DENIED_REASON_MASK = 0x3FF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the radio or talkgroup
     * @param second word, with the extended function
     */
    public ExtendedFunction(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.EXTENDED_FUNCTION;
    }

    /**
     * Indicates if the function is for a talkgroup and not for a radio.
     */
    public boolean isGroup()
    {
        return getWord(1).isGroup();
    }

    /**
     * Extended function opcode
     */
    public int getOpcode()
    {
        return getWord(1).getAddress();
    }

    /**
     * Describes the extended function, for an opcode that is known.
     * @return description or null
     */
    public String getDescription()
    {
        if(isGroup())
        {
            return null;
        }

        int opcode = getOpcode();

        switch(opcode)
        {
            case 0x26E8:
                return "EMERGENCY ALARM ACKNOWLEDGE";
            case 0x2C04:
                return "DENIED INVALID TALKGROUP";
            case 0x2C11:
                return "DENIED ANNOUNCEMENT LISTEN ONLY";
            case 0x2C12:
                return "DENIED CLEAR TRANSMIT ONLY";
            case 0x2C13:
                return "DENIED LISTEN ONLY";
            case 0x2C14:
                return "DENIED NO PRIVATE CALL";
            case 0x2C15:
                return "DENIED PRIVATE CALL INVALID ID";
            case 0x2C16:
                return "DENIED NO INTERCONNECT";
            case 0x2C20:
                return "DENIED UNSUPPORTED MODE";
            case 0x2C41:
                return "DENIED PRIVATE CALL TARGET OFFLINE";
            case 0x2C47:
                return "DENIED GROUP BUSY CALL IN PROGRESS";
            case 0x2C48:
                return "DENIED PRIVATE CALL RING TARGET OFFLINE";
            case 0x2C4A:
                return "DENIED FORBIDDEN ON SITE";
            case 0x2C4E:
                return "DENIED CALL ALERT INVALID ID";
            case 0x2C4F:
                return "DENIED CALL ALERT TARGET OFFLINE";
            case 0x2C56:
                return "DENIED RADIO WRONG MODULATION";
            case 0x2C60:
                return "DENIED OMNILINK TRESPASS";
            case 0x2C65:
                return "DENIED RADIO ID";
            case 0x2C66:
                return "DENIED TALKGROUP ID";
            case 0x2C90:
                return "DENIED GROUP BUSY CALL STARTING";
            case 0x2C96:
                return "DENIED PRIVATE CALL TARGET BUSY";
            case 0x8301:
                return "FAILSOFT ASSIGN";
            case 0x8302:
                return "SELECTOR UNLOCKED";
            case 0x8303:
                return "SELECTOR LOCKED";
            case 0x8305:
                return "FAILSOFT CANCELED";
            case 0x8307:
                return "RADIO INHIBITED";
            case 0x8308:
                return "RADIO UNINHIBITED";
            case 0x8312:
                return "SELECTOR UNLOCK";
            case 0x8313:
                return "SELECTOR LOCK";
            case 0x8315:
                return "FAILSOFT CANCEL";
            case 0x8317:
                return "RADIO INHIBIT";
            case 0x8318:
                return "RADIO UNINHIBIT";
            default:
                if(0x26F0 <= opcode && opcode <= 0x26FF)
                {
                    return "MESSAGE ACKNOWLEDGE";
                }
                else if((opcode & DENIED_MASK) == DENIED)
                {
                    return "DENIED REASON:" + String.format("%03X", opcode & DENIED_REASON_MASK);
                }

                return null;
        }
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        String description = getDescription();

        if(description != null)
        {
            sb.append(" ").append(description);
        }

        sb.append(isGroup() ? " TALKGROUP:" : " RADIO:");
        sb.append(isGroup() ? toTalkgroup(getWord(0).getAddress()) : getWord(0).getAddress());
        sb.append(" OPCODE:").append(String.format("%04X", getOpcode()));
        return sb.toString();
    }
}
