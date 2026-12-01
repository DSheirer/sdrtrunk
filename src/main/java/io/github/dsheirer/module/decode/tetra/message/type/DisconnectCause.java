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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * DisconnectCause information element values
 */
public enum DisconnectCause
{
    CAUSE_NOT_DEFINED(0, "CAUSE NOT DEFINED"),
    USER_REQUEST(1, "USER REQUEST"),
    CALLED_PARTY_BUSY(2, "CALLED PARTY BUSY"),
    CALLED_PARTY_NOT_REACHABLE(3, "CALLED PARTY NOT REACHABLE"),
    NO_ENCRYPTION_SUPPORT(4, "NO ENCRYPTION SUPPORT"),
    CONGESTION(5, "CONGESTION"),
    NOT_ALLOWED_TRAFFIC_CASE(6, "NOT ALLOWED TRAFFIC CASE"),
    INCOMPATIBLE_TRAFFIC_CASE(7, "INCOMPATIBLE TRAFFIC CASE"),
    SERVICE_NOT_AVAILABLE(8, "SERVICE NOT AVAILABLE"),
    PREEMPTIVE_USE_OF_RESOURCE(9, "PREEMPTIVE USE OF RESOURCE"),
    INVALID_CALL_IDENTIFIER(10, "INVALID CALL IDENTIFIER"),
    CALL_REJECTED(11, "CALL REJECTED"),
    NO_IDLE_CC_ENTITY(12, "NO IDLE CC ENTITY"),
    TIMER_EXPIRED(13, "TIMER EXPIRED"),
    SWMI_REQUESTED_DISCONNECT(14, "SWMI REQUESTED DISCONNECT"),
    ACKNOWLEDGED_SERVICE_NOT_COMPLETED(15, "ACKNOWLEDGED SERVICE NOT COMPLETED"),
    UNKNOWN_IDENTITY(16, "UNKNOWN IDENTITY"),
    SS_SPECIFIC_DISCONNECT(17, "SS SPECIFIC DISCONNECT"),
    UNKNOWN_EXTERNAL_IDENTITY(18, "UNKNOWN EXTERNAL IDENTITY"),
    CALL_RESTORATION_FAILED(19, "CALL RESTORATION FAILED"),
    CALLED_PARTY_REQUIRES_ENCRYPTION(20, "CALLED PARTY REQUIRES ENCRYPTION"),
    CONCURRENT_SETUP_NOT_SUPPORTED(21, "CONCURRENT SETUP NOT SUPPORTED"),
    SAME_DM_GATE(22, "SAME DM GATE"),
    NON_CALL_OWNER_DISCONNECT(23, "NON CALL OWNER DISCONNECT"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    DisconnectCause(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    public int getValue()
    {
        return mValue;
    }

    /**
     * Entry for the transmitted value
     */
    public static DisconnectCause fromValue(int value)
    {
        for(DisconnectCause entry: values())
        {
            if(entry.mValue == value)
            {
                return entry;
            }
        }

        return RESERVED;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
