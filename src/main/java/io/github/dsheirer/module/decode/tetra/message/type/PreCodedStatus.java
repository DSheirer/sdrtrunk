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
 * Pre-coded status value (EN 300 392-2 clause 14.8.34).  Zero is the emergency status and values 31744 - 32767 carry
 * SDS-TL short reports.
 */
public record PreCodedStatus(int value)
{
    public boolean isEmergency()
    {
        return value == 0;
    }

    /**
     * Indicates an SDS-TL short report: the upper six bits are 011111
     */
    public boolean isSdsShortReport()
    {
        return (value >> 10) == 0x1F;
    }

    @Override
    public String toString()
    {
        if(isEmergency())
        {
            return "STATUS:0 EMERGENCY";
        }

        if(isSdsShortReport())
        {
            return "SDS SHORT REPORT TYPE:" + ((value >> 8) & 0x3) + " MESSAGE REFERENCE:" + (value & 0xFF);
        }

        return "STATUS:" + value;
    }
}
