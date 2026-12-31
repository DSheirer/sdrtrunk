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
 * Codes of the requests in a service control datagram.  The names are descriptive, and the requests haven't been observed
 * in recordings.
 */
public enum ServiceRequest
{
    //The three profile selections have the same fields.  The second and third have additional behavior.
    PROFILE_SELECTION_1(1, 2, ""),
    PROFILE_SELECTION_2(2, 2, ""),
    PROFILE_SELECTION_3(3, 2, ""),
    //The value also has a long form, for a text destination
    DESTINATION(4, 9, ""),
    END_CALL(5, 0, "END CALL"),
    ACCEPT_CALL(6, 0, "ACCEPT CALL"),
    REJECT_CALL(7, 0, "REJECT CALL"),
    TIMER_START(8, 2, "TIMER START"),
    TIMER_CANCEL(9, 0, "TIMER CANCEL"),
    UNKNOWN(-1, -1, "");

    private final int mCode;
    private final int mValueLength;
    private final String mLabel;

    ServiceRequest(int code, int valueLength, String label)
    {
        mCode = code;
        mValueLength = valueLength;
        mLabel = label;
    }

    /**
     * Number of octets in the request's value
     */
    int getValueLength()
    {
        return mValueLength;
    }

    boolean isProfileSelection()
    {
        return this == PROFILE_SELECTION_1 || this == PROFILE_SELECTION_2 || this == PROFILE_SELECTION_3;
    }

    public static ServiceRequest fromValue(int code)
    {
        for(ServiceRequest request: values())
        {
            if(request.mCode == code)
            {
                return request;
            }
        }

        return UNKNOWN;
    }

    /**
     * Label, or an empty string for the requests that are described by their value
     */
    @Override
    public String toString()
    {
        return mLabel;
    }
}
