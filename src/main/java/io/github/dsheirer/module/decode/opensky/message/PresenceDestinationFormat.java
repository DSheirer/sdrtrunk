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
 * Formats of the speed dial and alert destinations in a presence message
 */
public enum PresenceDestinationFormat
{
    AT_PREFIXED,
    PLAIN;

    private static final String AT_PREFIX = "@";

    public static PresenceDestinationFormat fromValue(String destination)
    {
        return destination.startsWith(AT_PREFIX) ? AT_PREFIXED : PLAIN;
    }
}
