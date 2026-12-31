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
import io.github.dsheirer.bits.LongField;
import java.util.List;

/**
 * Presence record 0A.  The meanings of its fields are unknown, and the fields that aren't numbers are hexadecimal.
 */
public final class PresenceParameters extends PresenceRecord
{
    private static final int PREFIX_START = 8;
    private static final int PREFIX_OCTETS = 7;
    private static final LongField VALUE = LongField.length32(64);
    private static final IntField WORD = IntField.length16(96);
    private static final int BLOCK_START = 112;
    private static final int BLOCK_OCTETS = 9;
    private static final IntField FLAG = IntField.length8(184);
    private static final IntField REFERENCE = IntField.length16(192);
    private static final IntField COUNT = IntField.length8(208);
    private static final int VALUES_START = 216;
    private static final int FIXED_OCTETS = 27;

    PresenceParameters(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() >= FIXED_OCTETS && getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return FIXED_OCTETS + 2 * getInt(COUNT);
    }

    public String getPrefix()
    {
        return getHex(PREFIX_START, PREFIX_OCTETS);
    }

    public long getValue()
    {
        return getLong(VALUE);
    }

    public int getWord()
    {
        return getInt(WORD);
    }

    public String getBlock()
    {
        return getHex(BLOCK_START, BLOCK_OCTETS);
    }

    public int getFlag()
    {
        return getInt(FLAG);
    }

    public int getReference()
    {
        return getInt(REFERENCE);
    }

    public List<Integer> getValues()
    {
        return getWords(VALUES_START, getInt(COUNT));
    }

    @Override
    public String toString()
    {
        return "Parameters[prefix=" + getPrefix() + ", value=" + getValue() + ", word=" + getWord() + ", block=" +
            getBlock() + ", flag=" + getFlag() + ", reference=" + getReference() + ", values=" + getValues() + "]";
    }
}
