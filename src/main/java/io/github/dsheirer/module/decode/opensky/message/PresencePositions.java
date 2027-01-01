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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Presence record 06, which ends the segment.  The third value is probably a stamp that
 * identifies the profile data, since a radio keeps it and returns it when it registers again.
 */
public final class PresencePositions extends PresenceRecord
{
    private static final IntField SECONDARY_POSITIONS = IntField.length16(8);
    private static final IntField SELECTED_POSITIONS = IntField.length16(24);
    private static final IntField RAW_VALUE = IntField.length16(40);
    private static final int OCTETS = 7;

    PresencePositions(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() == OCTETS;
    }

    @Override
    int getOctets()
    {
        return OCTETS;
    }

    /**
     * Mask for the additional configured profile
     */
    public int getSecondaryPositions()
    {
        return getInt(SECONDARY_POSITIONS);
    }

    /**
     * Mask for the selected profile
     */
    public int getSelectedPositions()
    {
        return getInt(SELECTED_POSITIONS);
    }

    public int getRawValue()
    {
        return getInt(RAW_VALUE);
    }

    @Override
    public String toString()
    {
        return "SECONDARY POSITIONS:%04X SELECTED POSITIONS:%04X RAW:%04X".formatted(getSecondaryPositions(),
            getSelectedPositions(), getRawValue());
    }
}
