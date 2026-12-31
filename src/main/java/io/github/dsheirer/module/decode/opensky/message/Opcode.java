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
package io.github.dsheirer.module.decode.opensky.message;

/**
 * Opcodes of the data link messages: the first two octets of a frame's information field.  Site broadcasts all start with
 * 2A.  The frames to all units and the frames to one unit have separate opcodes.  Security messages, and the messages in
 * datagrams, don't have an opcode.
 */
public enum Opcode
{
    //Site broadcasts
    CHANNEL_BROADCAST(0x2A10, true),
    OTHER_CHANNEL_BROADCAST(0x2A11, true),
    NETWORK_PARAMETERS_1_BROADCAST(0x2A14, true),
    NETWORK_PARAMETERS_2_BROADCAST(0x2A15, true),
    NEIGHBOR_CHANNEL_BROADCAST(0x2A16, true),
    SITE_BROADCAST(0x2A1E, true),
    NEIGHBOR_BROADCAST(0x2A1F, true),
    NEIGHBOR_LIST_BROADCAST(0x2A20, true),
    CALLSIGN_BROADCAST(0x2A21, true),
    POSITION_RECORD_BROADCAST(0x2A22, true),
    TALKGROUP_SET_BROADCAST(0x2A28, true),
    TALKGROUP_SET_REMOVAL(0x2A29, true),

    //Management of the temporary equipment identifiers (TEI), also in frames to all units
    TEI_REQUEST(0x0F01, true),
    TEI_ASSIGNMENT(0x0F02, true),
    TEI_CHECK(0x0F04, true),
    TEI_CHECK_RESPONSE(0x0F05, true),
    TEI_REMOVAL(0x0F06, true),

    //Frames to one unit
    REGISTRATION_ACCEPT(0x0003, false),
    SERVICE_MESSAGE(0x000B, false),

    UNKNOWN(-1, false);

    private final int mValue;
    private final boolean mBroadcast;

    Opcode(int value, boolean broadcast)
    {
        mValue = value;
        mBroadcast = broadcast;
    }

    /** Value of the two octets, or -1 for UNKNOWN */
    public int getValue()
    {
        return mValue;
    }

    /** Indicates that the message is in a frame to all units, instead of a frame to one unit. */
    public boolean isBroadcast()
    {
        return mBroadcast;
    }

    /**
     * Finds an opcode
     * @param value of the first two octets
     * @param broadcast true for a frame to all units, or false for a frame to one unit
     * @return opcode, or UNKNOWN
     */
    public static Opcode fromValue(int value, boolean broadcast)
    {
        for(Opcode opcode : values())
        {
            if(opcode.mValue == value && opcode.mBroadcast == broadcast)
            {
                return opcode;
            }
        }

        return UNKNOWN;
    }
}
