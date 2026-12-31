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
 * Candidate meanings of the reason in a call setup failure, service BF, and a network call release, service C2, which
 * haven't been observed in recordings.  Some depend on the state of the call.
 */
public enum NetworkCallReason
{
    UNAVAILABLE,
    NETWORK_ERROR,
    BUSY,
    HANGUP_OR_REJECT,
    UNAVAILABLE_OR_TIMED_OUT,
    TIMED_OUT_OR_UNAVAILABLE_OR_REJECT,
    UNKNOWN;

    public static NetworkCallReason fromValue(int value)
    {
        return switch(value)
        {
            case 0, 1, 2, 6, 7, 14, 15, 16, 17, 20, 21 -> UNAVAILABLE;
            case 3, 4, 8, 9, 19, 22 -> NETWORK_ERROR;
            case 5, 11 -> BUSY;
            case 10 -> UNAVAILABLE_OR_TIMED_OUT;
            case 13 -> HANGUP_OR_REJECT;
            case 18 -> TIMED_OUT_OR_UNAVAILABLE_OR_REJECT;
            default -> UNKNOWN;
        };
    }
}
