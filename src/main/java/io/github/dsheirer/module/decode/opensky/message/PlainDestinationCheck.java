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
 * Check of a plain destination against the radio's own identifier.  The meanings are candidates, since presence messages
 * haven't been observed in recordings.
 */
public enum PlainDestinationCheck
{
    REJECT,
    NO_PREFIX_CHECK,
    SAME_AGENCY,
    SAME_REGION_AND_AGENCY,
    UNKNOWN;

    public static PlainDestinationCheck fromValue(int value)
    {
        return switch(value)
        {
            case 0, 1 -> REJECT;
            case 2, 3 -> NO_PREFIX_CHECK;
            case 4 -> SAME_AGENCY;
            case 5 -> SAME_REGION_AND_AGENCY;
            default -> UNKNOWN;
        };
    }
}
