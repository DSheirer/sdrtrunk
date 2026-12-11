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
 * FICH frame indicator (FI): radio channel type of the frame.
 */
public enum FrameIndicator
{
    HEADER("HC", "HEADER"),
    COMMUNICATION("CC", "COMMUNICATION"),
    TERMINATOR("TC", "TERMINATOR"),
    TEST("TEST", "TEST");

    private final String mLabel;
    private final String mDescription;

    FrameIndicator(String label, String description)
    {
        mLabel = label;
        mDescription = description;
    }

    /**
     * Short label: HC, CC, TC or TEST
     */
    public String getLabel()
    {
        return mLabel;
    }

    @Override
    public String toString()
    {
        return mDescription;
    }

    /**
     * Lookup the frame indicator from the 2-bit field value.
     */
    public static FrameIndicator fromValue(int value)
    {
        return values()[value & 0x3];
    }
}
