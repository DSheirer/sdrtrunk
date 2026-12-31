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
import java.util.ArrayList;
import java.util.List;

/**
 * Presence record 0B, with up to ten texts that each end with a zero octet
 */
public final class PresenceTextList extends PresenceRecord
{
    private static final IntField LENGTH = IntField.length8(8);
    private static final IntField CHARACTER = IntField.length8(16);
    private static final int FIXED_OCTETS = 2;
    private static final int MAX_LENGTH = 96;
    private static final int MAX_STRINGS = 10;

    PresenceTextList(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() >= FIXED_OCTETS && getInt(LENGTH) <= MAX_LENGTH &&
            getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return FIXED_OCTETS + getInt(LENGTH);
    }

    /**
     * Texts that precede the first empty one
     */
    public List<String> getStrings()
    {
        List<String> strings = new ArrayList<>();
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < getInt(LENGTH) && strings.size() < MAX_STRINGS; x++)
        {
            int character = getInt(CHARACTER, CHARACTER.width() * x);

            if(character != 0)
            {
                sb.append((char)character);
            }
            else if(sb.isEmpty())
            {
                return strings;
            }
            else
            {
                strings.add(sb.toString());
                sb.setLength(0);
            }
        }

        if(!sb.isEmpty())
        {
            strings.add(sb.toString());
        }

        return strings;
    }

    @Override
    public String toString()
    {
        return "TextList[strings=" + getStrings() + "]";
    }
}
