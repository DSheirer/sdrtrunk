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
 * Emergency handling of a profile, with descriptive names.  The profile group modes use the profile's emergency group.
 * The meanings are candidates, since presence messages haven't been observed in recordings.
 */
public enum EmergencyMode
{
    DISABLED,
    ALERT_REQUEST,
    PROFILE_GROUP,
    SELECTED_AND_PROFILE_GROUP,
    UNKNOWN;

    public static EmergencyMode fromValue(int value)
    {
        return switch(value)
        {
            case 0 -> DISABLED;
            case 1 -> ALERT_REQUEST;
            case 2 -> PROFILE_GROUP;
            case 3 -> SELECTED_AND_PROFILE_GROUP;
            default -> UNKNOWN;
        };
    }
}
