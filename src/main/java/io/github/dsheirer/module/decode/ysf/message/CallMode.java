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

package io.github.dsheirer.module.decode.ysf.message;

/**
 * FICH call mode (CM).
 */
public enum CallMode
{
    GROUP_CQ("GROUP/CQ"),
    RADIO_ID("RADIO ID"),
    RESERVED("RESERVED"),
    INDIVIDUAL("INDIVIDUAL");

    private final String mLabel;

    CallMode(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Lookup the call mode from the 2-bit field value.
     */
    public static CallMode fromValue(int value)
    {
        return values()[value & 0x3];
    }
}
