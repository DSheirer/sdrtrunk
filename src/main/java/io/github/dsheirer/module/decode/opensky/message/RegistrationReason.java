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
 * Candidate meanings of the reason in a network negative acknowledgement, service 97, which hasn't been observed in
 * recordings.
 */
public enum RegistrationReason
{
    VOICE_DENIED, BAD_VOICE_ID, BAD_PASSWORD, VERSION_FALLBACK, HOME_DOWN, SERVER_BUSY,
    MAX_USERS, NAS_BUSY, NO_AUTH_M, NOT_SUPPORTED, UNKNOWN;

    public static RegistrationReason fromValue(int value)
    {
        return switch(value)
        {
            case 1 -> VOICE_DENIED;
            case 2 -> BAD_VOICE_ID;
            case 6, 13 -> BAD_PASSWORD;
            case 7 -> VERSION_FALLBACK;
            case 8 -> HOME_DOWN;
            case 9 -> SERVER_BUSY;
            case 11 -> MAX_USERS;
            case 12 -> NAS_BUSY;
            case 14 -> NO_AUTH_M;
            case 15 -> NOT_SUPPORTED;
            default -> UNKNOWN;
        };
    }
}
