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
 * Presence record 09.  Bit n of the mask refers to profile n.  Mode 2 supplies sixteen values.
 */
public final class ProfileTable extends PresenceRecord
{
    private static final IntField FIRST = IntField.length8(8);
    private static final IntField SECOND = IntField.length8(16);
    private static final IntField PROFILE_MASK = IntField.length16(24);
    private static final IntField SELECTOR = IntField.length8(40);
    private static final IntField MODE = IntField.length8(48);
    private static final IntField VALUE = IntField.length8(56);
    private static final int FIXED_OCTETS = 7;
    private static final int MODE_VALUES = 2;
    private static final int VALUE_COUNT = 16;

    ProfileTable(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() >= FIXED_OCTETS && getMode() <= MODE_VALUES && getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return FIXED_OCTETS + getValueCount();
    }

    private int getValueCount()
    {
        return getMode() == MODE_VALUES ? VALUE_COUNT : 0;
    }

    public int getFirst()
    {
        return getInt(FIRST);
    }

    public int getSecond()
    {
        return getInt(SECOND);
    }

    public int getProfileMask()
    {
        return getInt(PROFILE_MASK);
    }

    public int getSelector()
    {
        return getInt(SELECTOR);
    }

    public int getMode()
    {
        return getInt(MODE);
    }

    /**
     * Values, or an empty list if the mode doesn't have them
     */
    public List<Integer> getValues()
    {
        List<Integer> values = new ArrayList<>();

        for(int x = 0; x < getValueCount(); x++)
        {
            values.add(getInt(VALUE, VALUE.width() * x));
        }

        return values;
    }

    @Override
    public String toString()
    {
        return "ProfileTable[first=" + getFirst() + ", second=" + getSecond() + ", profileMask=" + getProfileMask() +
            ", selector=" + getSelector() + ", mode=" + getMode() + ", values=" + getValues() + "]";
    }
}
