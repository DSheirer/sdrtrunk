/*
 * *****************************************************************************
 * Copyright (C) 2014-2027 Dennis Sheirer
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
 * Candidate meanings of the reason in a radio's call reject, service B6, and call release, service B7, which haven't
 * been observed in recordings.  The same value can have a different meaning in each of them, and in the messages from
 * the network (see NetworkCallReason).
 */
public enum RadioCallReason
{
    CALL_DECLINED(ServiceType.CALL_REJECT, 0x01),
    INCOMING_CALL_DISABLED(ServiceType.CALL_REJECT, 0x02),
    OUTGOING_SETUP_IN_PROGRESS(ServiceType.CALL_REJECT, 0x05),
    ACCEPT_RETRY_LIMIT(ServiceType.CALL_REJECT, 0x12),

    END_CALL(ServiceType.CALL_RELEASE, 0x09),
    CONNECTED_CALL_TIMEOUT(ServiceType.CALL_RELEASE, 0x0A),
    CALL_SETUP_TIMEOUT(ServiceType.CALL_RELEASE, 0x12),

    UNKNOWN(ServiceType.UNKNOWN, -1);

    private final ServiceType mType;
    private final int mCode;

    RadioCallReason(ServiceType type, int code)
    {
        mType = type;
        mCode = code;
    }

    /**
     * Finds a reason
     * @param type of message that has the reason
     * @param value of the reason
     * @return reason, or UNKNOWN
     */
    public static RadioCallReason fromValue(ServiceType type, int value)
    {
        for(RadioCallReason reason : values())
        {
            if(reason.mType == type && reason.mCode == value)
            {
                return reason;
            }
        }

        return UNKNOWN;
    }
}
