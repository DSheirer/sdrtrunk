/*
 * *****************************************************************************
 * Copyright (C) 2014-2027 Dennis Sheirer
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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;

/**
 * Item in a prefixed presence fragment, record 0E.  The fields are relative to the item's type, and are followed by the
 * item's value, which can continue in another fragment.
 */
public final class PresenceFragmentItem extends MessageFields
{
    static final int HEADER_OCTETS = 3;
    private static final IntField TYPE = IntField.length8(0);
    //The low octet is first
    private static final FragmentedIntField LENGTH = FragmentedIntField.of(16, 17, 18, 19, 20, 21, 22, 23, 8, 9, 10, 11,
        12, 13, 14, 15);
    private final int mFragmentOctets;

    /**
     * Constructs an instance
     * @param message with the item
     * @param offset to the item's type
     * @param fragmentOctets from the start of the item to the end of the fragment's payload
     */
    PresenceFragmentItem(CorrectedBinaryMessage message, int offset, int fragmentOctets)
    {
        super(message, offset);
        mFragmentOctets = fragmentOctets;
    }

    /**
     * Number of octets in the item, including those that continue in another fragment
     */
    int getOctets()
    {
        return HEADER_OCTETS + getLength();
    }

    public int getType()
    {
        return getInt(TYPE);
    }

    /**
     * Number of octets in the value
     */
    public int getLength()
    {
        return getInt(LENGTH);
    }

    /**
     * Indicates if the fragment has all of the value
     */
    public boolean isComplete()
    {
        return getOctets() <= mFragmentOctets;
    }

    @Override
    public String toString()
    {
        return "TYPE:" + getType() + " OCTETS:" + getLength() + (isComplete() ? "" : " (PARTIAL)");
    }
}
