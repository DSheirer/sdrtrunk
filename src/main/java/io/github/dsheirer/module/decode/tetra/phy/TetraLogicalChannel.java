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

package io.github.dsheirer.module.decode.tetra.phy;

/**
 * TETRA logical channels decoded by the message framer
 */
public enum TetraLogicalChannel
{
    BSCH("BSCH"),
    AACH("AACH"),
    SCH_F("SCH/F"),
    SCH_HD("SCH/HD"),
    STCH("STCH"),
    TCH("TCH"),
    //Direct Mode Operation
    DM_SCH_S("DM SCH/S"),
    DM_SCH_H("DM SCH/H"),
    DM_SCH_F("DM SCH/F"),
    DM_STCH("DM STCH"),
    DM_TCH("DM TCH");

    private final String mLabel;

    TetraLogicalChannel(String label)
    {
        mLabel = label;
    }

    public boolean isDirectMode()
    {
        return ordinal() >= DM_SCH_S.ordinal();
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
