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

import java.util.Arrays;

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
    EMERGENCY_REQUEST(0x82, "EMERGENCY REQUEST", Category.EMERGENCY),
    EMERGENCY_CLEAR_REQUEST(0x83, "EMERGENCY CLEAR REQUEST", Category.EMERGENCY),
    NETWORK_ACKNOWLEDGE(0x96, "NETWORK ACKNOWLEDGE"),
    NETWORK_NEGATIVE_ACKNOWLEDGE(0x97, "NETWORK NEGATIVE ACKNOWLEDGE"),
    PRESENCE(0x98, "PRESENCE"),
    PAGE(0x99, "PAGE"),
    PROFILE_ACKNOWLEDGE(0x9A, "PROFILE ACKNOWLEDGE"),
    PROFILE_NEGATIVE_ACKNOWLEDGE(0x9B, "PROFILE NEGATIVE ACKNOWLEDGE"),
    DEREGISTRATION_ACKNOWLEDGE(0x9C, "DEREGISTRATION ACKNOWLEDGE"),
    NETWORK_OTHER_ACKNOWLEDGE(0x9D, "NETWORK OTHER ACKNOWLEDGE"),
    TEAR_DOWN_ACKNOWLEDGE(0xAB, "TEAR DOWN ACKNOWLEDGE"),
    EMERGENCY_ACKNOWLEDGE(0x84, "EMERGENCY ACKNOWLEDGE", Category.EMERGENCY),
    EMERGENCY_CLEAR_ACKNOWLEDGE(0x85, "EMERGENCY CLEAR ACKNOWLEDGE", Category.EMERGENCY),
    //Candidate call control messages from the radio, not observed in recordings.  The two acknowledges respond
    //to a network call release and a call connect.
    CALL_SETUP(0xB4, "CALL SETUP", Category.CALL, 53),
    CALL_ACCEPT(0xB5, "CALL ACCEPT", Category.CALL, 36),
    CALL_REJECT(0xB6, "CALL REJECT", Category.CALL, 27),
    CALL_RELEASE(0xB7, "CALL RELEASE", Category.CALL, 29),
    CALL_RELEASE_ACKNOWLEDGE(0xB8, "CALL RELEASE ACKNOWLEDGE", Category.CALL, 26),
    CALL_CONNECT_ACKNOWLEDGE(0xB9, "CALL CONNECT ACKNOWLEDGE", Category.CALL, 26),
    //Candidate call control messages from the network, not observed in recordings
    CALL_SETUP_RESPONSE(0xBE, "CALL SETUP RESPONSE", Category.CALL, 27),
    CALL_SETUP_FAILURE(0xBF, "CALL SETUP FAILURE", Category.CALL, 23),
    CALL_INCOMING(0xC0, "INCOMING CALL", Category.CALL, 64),
    CALL_CONNECT(0xC1, "CALL CONNECT", Category.CALL, 85),
    CALL_NETWORK_RELEASE(0xC2, "NETWORK CALL RELEASE", Category.CALL, 29),
    CALL_NETWORK_RELEASE_ACKNOWLEDGE(0xC3, "NETWORK CALL RELEASE ACKNOWLEDGE", Category.CALL, 26),
    ALERT_REQUEST(0x78, "ALERT REQUEST", Category.ALERT),
    ALERT_RESULT_ACKNOWLEDGE(0x79, "ALERT RESULT ACKNOWLEDGE", Category.ALERT),
    ALERT_ACKNOWLEDGE(0x7A, "ALERT ACKNOWLEDGE", Category.ALERT),
    ALERT_PROGRESS(0x7B, "ALERT PROGRESS", Category.ALERT),
    ALERT_RESULT(0x7C, "ALERT RESULT", Category.ALERT),
    ALERT_RECEIVED(0x7D, "ALERT RECEIVED", Category.ALERT),
    UNKNOWN(-1, "UNKNOWN");

    /** Services that have fields in common */
    private enum Category
    {
        CALL, ALERT, EMERGENCY, OTHER
    }

    private final Category mCategory;
    private final int mCallLength;
    private final int mCode;
    private final String mLabel;
    private static final ServiceType[] LOOKUP = new ServiceType[256];

    static
    {
        Arrays.fill(LOOKUP, UNKNOWN);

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
        this(code, label, Category.OTHER);
    }

    ServiceType(int code, String label, Category category)
    {
        this(code, label, category, 0);
    }

    ServiceType(int code, String label, Category category, int callLength)
    {
        mCategory = category;
        mCallLength = callLength;
        mCode = code;
        mLabel = label;
    }

    /** Length including the 49, version and type octets, or zero for other service families. */
    int getCallLength()
    {
        return mCallLength;
    }

    /**
     * Indicates if this type is the response to a request.  A match alone doesn't establish that two messages belong to one
     * radio.
     */
    public boolean matchesRequest(ServiceType request, int requestSequence, int responseSequence)
    {
        if(requestSequence < 0 || requestSequence > 255 || responseSequence < 0 || responseSequence > 255)
        {
            return false;
        }

        if(this == CALL_CONNECT || this == CALL_NETWORK_RELEASE)
        {
            return request == CALL_ACCEPT;
        }

        return requestSequence == responseSequence && switch(this)
        {
            case EMERGENCY_ACKNOWLEDGE -> request == EMERGENCY_REQUEST;
            case EMERGENCY_CLEAR_ACKNOWLEDGE -> request == EMERGENCY_CLEAR_REQUEST;
            case CALL_SETUP_RESPONSE, CALL_SETUP_FAILURE -> request == CALL_SETUP;
            case CALL_NETWORK_RELEASE_ACKNOWLEDGE -> request == CALL_RELEASE;
            case ALERT_PROGRESS -> request == ALERT_REQUEST;
            case ALERT_RESULT_ACKNOWLEDGE -> request == ALERT_RESULT;
            case ALERT_ACKNOWLEDGE -> request == ALERT_RECEIVED;
            default -> false;
        };
    }

    boolean isEmergency()
    {
        return mCategory == Category.EMERGENCY;
    }

    boolean isAlert()
    {
        return mCategory == Category.ALERT;
    }

    boolean isCall()
    {
        return mCategory == Category.CALL;
    }

    static ServiceType fromValue(int value, int length)
    {
        ServiceType type = fromValue(value);
        return type.mCallLength == 0 || type.mCallLength == length ? type : UNKNOWN;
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
