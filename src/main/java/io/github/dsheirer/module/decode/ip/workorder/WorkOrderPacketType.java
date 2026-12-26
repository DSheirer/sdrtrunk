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

package io.github.dsheirer.module.decode.ip.workorder;

/**
 * Content types of the work order protocol
 */
public enum WorkOrderPacketType
{
    SESSION_START("WORK ORDER SESSION START"),
    ACKNOWLEDGE("WORK ORDER ACKNOWLEDGE"),
    DETAILS("WORK ORDER DETAILS"),
    DETAILS_CONTINUED("WORK ORDER DETAILS CONTINUED"),
    STATUS("WORK ORDER STATUS"),
    UNKNOWN("WORK ORDER UNKNOWN");

    private final String mLabel;

    WorkOrderPacketType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
