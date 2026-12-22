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

package io.github.dsheirer.module.decode.m17.message;

/**
 * Content of the link setup metadata (META) field when the transmission isn't encrypted
 */
public enum MetaType
{
    TEXT,
    GNSS,
    EXTENDED_CALLSIGN,
    RESERVED;

    private static final MetaType[] VALUES = values();

    /**
     * Metadata type for the 2-bit encryption subtype field value
     */
    public static MetaType fromValue(int value)
    {
        return VALUES[value & 3];
    }
}
