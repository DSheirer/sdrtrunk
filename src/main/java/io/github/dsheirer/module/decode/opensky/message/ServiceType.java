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
 * Types of service message.  The radio sends the requests, and the network sends their acknowledgements, presence and page.
 * These codes identify the inner service type, not the outer link opcode.  Only the network acknowledge, profile
 * acknowledge and deregistration acknowledge have been observed.  The meaning of tear down is inferred, and the purpose of
 * the two other acknowledges is unknown.
 */
public enum ServiceType
{
    REGISTRATION_REQUEST(0x64, "REGISTRATION REQUEST"),
    DEREGISTRATION_REQUEST(0x65, "DEREGISTRATION REQUEST"),
    RADIO_ACKNOWLEDGE(0x66, "RADIO ACKNOWLEDGE"),
    RADIO_NEGATIVE_ACKNOWLEDGE(0x67, "RADIO NEGATIVE ACKNOWLEDGE"),
    PROFILE_CHANGE_REQUEST(0x68, "PROFILE CHANGE REQUEST"),
    RADIO_OTHER_ACKNOWLEDGE(0x69, "RADIO OTHER ACKNOWLEDGE"),
    TEAR_DOWN_REQUEST(0xAA, "TEAR DOWN REQUEST"),
    EMERGENCY_REQUEST(0x82, "EMERGENCY REQUEST"),
    EMERGENCY_CLEAR_REQUEST(0x83, "EMERGENCY CLEAR REQUEST"),
    NETWORK_ACKNOWLEDGE(0x96, "NETWORK ACKNOWLEDGE"),
    NETWORK_NEGATIVE_ACKNOWLEDGE(0x97, "NETWORK NEGATIVE ACKNOWLEDGE"),
    PRESENCE(0x98, "PRESENCE"),
    PAGE(0x99, "PAGE"),
    PROFILE_ACKNOWLEDGE(0x9A, "PROFILE ACKNOWLEDGE"),
    PROFILE_NEGATIVE_ACKNOWLEDGE(0x9B, "PROFILE NEGATIVE ACKNOWLEDGE"),
    DEREGISTRATION_ACKNOWLEDGE(0x9C, "DEREGISTRATION ACKNOWLEDGE"),
    NETWORK_OTHER_ACKNOWLEDGE(0x9D, "NETWORK OTHER ACKNOWLEDGE"),
    TEAR_DOWN_ACKNOWLEDGE(0xAB, "TEAR DOWN ACKNOWLEDGE"),
    EMERGENCY_ACKNOWLEDGE(0x84, "EMERGENCY ACKNOWLEDGE"),
    EMERGENCY_CLEAR_ACKNOWLEDGE(0x85, "EMERGENCY CLEAR ACKNOWLEDGE"),
    UNKNOWN(-1, "UNKNOWN");

    private final int mCode;
    private final String mLabel;
    private static final ServiceType[] LOOKUP = new ServiceType[256];

    static
    {
        java.util.Arrays.fill(LOOKUP, UNKNOWN);

        for(ServiceType type: values())
        {
            if(type != UNKNOWN)
            {
                LOOKUP[type.mCode] = type;
            }
        }
    }

    ServiceType(int code, String label)
    {
        mCode = code;
        mLabel = label;
    }

    public static ServiceType fromValue(int value)
    {
        return value >= 0 && value < LOOKUP.length ? LOOKUP[value] : UNKNOWN;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
