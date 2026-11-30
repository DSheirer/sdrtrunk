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

package io.github.dsheirer.module.decode.moto.type;

import io.github.dsheirer.identifier.Role;

/**
 * Extended functions for a radio: the opcode in the address of a word with the extended function command (0x30B).
 * The role is the role of the radio in the first word of the message: FROM when the function answers a request that
 * the radio sent, TO when the function is a command to the radio.
 *
 * The opcodes are from OP25 tk_smartnet.py (boatbod/op25).
 */
public enum ExtendedFunctionType
{
    EMERGENCY_ALARM_ACKNOWLEDGE(0x26E8, "EMERGENCY ALARM ACKNOWLEDGE", Role.FROM),
    DENIED_INVALID_TALKGROUP(0x2C04, "DENIED INVALID TALKGROUP", Role.FROM),
    DENIED_ANNOUNCEMENT_LISTEN_ONLY(0x2C11, "DENIED ANNOUNCEMENT LISTEN ONLY", Role.FROM),
    DENIED_CLEAR_TRANSMIT_ONLY(0x2C12, "DENIED CLEAR TRANSMIT ONLY", Role.FROM),
    DENIED_LISTEN_ONLY(0x2C13, "DENIED LISTEN ONLY", Role.FROM),
    DENIED_NO_PRIVATE_CALL(0x2C14, "DENIED NO PRIVATE CALL", Role.FROM),
    DENIED_PRIVATE_CALL_INVALID_ID(0x2C15, "DENIED PRIVATE CALL INVALID ID", Role.FROM),
    DENIED_NO_INTERCONNECT(0x2C16, "DENIED NO INTERCONNECT", Role.FROM),
    DENIED_UNSUPPORTED_MODE(0x2C20, "DENIED UNSUPPORTED MODE", Role.FROM),
    DENIED_PRIVATE_CALL_TARGET_OFFLINE(0x2C41, "DENIED PRIVATE CALL TARGET OFFLINE", Role.FROM),
    DENIED_GROUP_BUSY_CALL_IN_PROGRESS(0x2C47, "DENIED GROUP BUSY CALL IN PROGRESS", Role.FROM),
    DENIED_PRIVATE_CALL_RING_TARGET_OFFLINE(0x2C48, "DENIED PRIVATE CALL RING TARGET OFFLINE", Role.FROM),
    DENIED_FORBIDDEN_ON_SITE(0x2C4A, "DENIED FORBIDDEN ON SITE", Role.FROM),
    DENIED_CALL_ALERT_INVALID_ID(0x2C4E, "DENIED CALL ALERT INVALID ID", Role.FROM),
    DENIED_CALL_ALERT_TARGET_OFFLINE(0x2C4F, "DENIED CALL ALERT TARGET OFFLINE", Role.FROM),
    DENIED_RADIO_WRONG_MODULATION(0x2C56, "DENIED RADIO WRONG MODULATION", Role.FROM),
    DENIED_OMNILINK_TRESPASS(0x2C60, "DENIED OMNILINK TRESPASS", Role.FROM),
    DENIED_RADIO_ID(0x2C65, "DENIED RADIO ID", Role.FROM),
    DENIED_TALKGROUP_ID(0x2C66, "DENIED TALKGROUP ID", Role.FROM),
    DENIED_GROUP_BUSY_CALL_STARTING(0x2C90, "DENIED GROUP BUSY CALL STARTING", Role.FROM),
    DENIED_PRIVATE_CALL_TARGET_BUSY(0x2C96, "DENIED PRIVATE CALL TARGET BUSY", Role.FROM),
    FAILSOFT_ASSIGN(0x8301, "FAILSOFT ASSIGN", Role.TO),
    SELECTOR_UNLOCKED(0x8302, "SELECTOR UNLOCKED", Role.FROM),
    SELECTOR_LOCKED(0x8303, "SELECTOR LOCKED", Role.FROM),
    FAILSOFT_CANCELED(0x8305, "FAILSOFT CANCELED", Role.FROM),
    RADIO_INHIBITED(0x8307, "RADIO INHIBITED", Role.FROM),
    RADIO_UNINHIBITED(0x8308, "RADIO UNINHIBITED", Role.FROM),
    SELECTOR_UNLOCK(0x8312, "SELECTOR UNLOCK", Role.TO),
    SELECTOR_LOCK(0x8313, "SELECTOR LOCK", Role.TO),
    FAILSOFT_CANCEL(0x8315, "FAILSOFT CANCEL", Role.TO),
    RADIO_INHIBIT(0x8317, "RADIO INHIBIT", Role.TO),
    RADIO_UNINHIBIT(0x8318, "RADIO UNINHIBIT", Role.TO),

    /**
     * Opcodes 0x26F0 to 0x26FF
     */
    MESSAGE_ACKNOWLEDGE(-1, "MESSAGE ACKNOWLEDGE", Role.FROM),

    /**
     * Opcodes 0x2C00 to 0x2FFF that are not listed above.  The low 10 bits are the reason.
     */
    DENIED(-1, "DENIED", Role.FROM),
    UNKNOWN(-1, "UNKNOWN", Role.FROM);

    private static final int DENIED_MASK = 0xFC00;
    private static final int DENIED_VALUE = 0x2C00;
    private static final int MESSAGE_ACKNOWLEDGE_MINIMUM = 0x26F0;
    private static final int MESSAGE_ACKNOWLEDGE_MAXIMUM = 0x26FF;
    private final int mOpcode;
    private final String mLabel;
    private final Role mRole;

    ExtendedFunctionType(int opcode, String label, Role role)
    {
        mOpcode = opcode;
        mLabel = label;
        mRole = role;
    }

    /**
     * Extended function type for the opcode.
     * @param opcode from the address of the extended function word
     * @return type, or UNKNOWN
     */
    public static ExtendedFunctionType fromOpcode(int opcode)
    {
        for(ExtendedFunctionType type : values())
        {
            if(type.mOpcode == opcode)
            {
                return type;
            }
        }

        if(MESSAGE_ACKNOWLEDGE_MINIMUM <= opcode && opcode <= MESSAGE_ACKNOWLEDGE_MAXIMUM)
        {
            return MESSAGE_ACKNOWLEDGE;
        }
        else if((opcode & DENIED_MASK) == DENIED_VALUE)
        {
            return DENIED;
        }

        return UNKNOWN;
    }

    /**
     * Role of the radio that the function is for
     */
    public Role getRole()
    {
        return mRole;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
