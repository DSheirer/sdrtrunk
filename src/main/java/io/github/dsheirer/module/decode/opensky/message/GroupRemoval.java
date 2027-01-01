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
 * Presence record 05, with a group to remove from the radio's stored group definitions.  The same message can also have
 * a new definition for the group.
 */
public final class GroupRemoval extends PresenceRecord
{
    private static final IntField ID = IntField.length16(8);
    private static final int OCTETS = 3;

    GroupRemoval(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() >= OCTETS;
    }

    @Override
    int getOctets()
    {
        return OCTETS;
    }

    public int getId()
    {
        return getInt(ID);
    }

    @Override
    public String toString()
    {
        return "GROUP REMOVAL:" + getId();
    }
}
