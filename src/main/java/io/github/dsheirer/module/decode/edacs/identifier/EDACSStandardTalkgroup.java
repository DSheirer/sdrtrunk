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

package io.github.dsheirer.module.decode.edacs.identifier;

/**
 * EDACS Standard and Networked talkgroup: an 11-bit value with a 4-bit agency, 4-bit fleet and 3-bit subfleet (AFS).
 */
public class EDACSStandardTalkgroup extends EDACSTalkgroup
{
    /**
     * Constructs an instance
     * @param value of the talkgroup
     */
    public EDACSStandardTalkgroup(int value)
    {
        super(value);
    }

    /**
     * Formats the talkgroup as agency-fleet-subfleet, for example 03-091 for talkgroup 457.
     */
    public String getAfs()
    {
        int value = getValue();
        return String.format("%02d-%02d%d", (value >> 7) & 0xF, (value >> 3) & 0xF, value & 0x7);
    }
}
