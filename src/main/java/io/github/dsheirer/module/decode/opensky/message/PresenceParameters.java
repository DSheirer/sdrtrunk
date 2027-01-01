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
 * Presence record 0A.  The first two octets after the tag are codes for the two formats of a destination.  The meanings
 * of the value, word, flag, reference and values are unknown, and the prefix and block are hexadecimal.
 */
public final class PresenceParameters extends PresenceRecord
{
    //These three fields are also the start of the prefix
    private static final IntField AT_PREFIXED_CODE = IntField.length8(8);
    private static final IntField PLAIN_CODE = IntField.length8(16);
    private static final IntField PROFILE_ZERO_FALLBACK = IntField.length8(24);
    private static final int PREFIX_START = 8;
    private static final int PREFIX_OCTETS = 7;
    private static final LongField VALUE = LongField.length32(64);
    private static final IntField WORD = IntField.length16(96);
    private static final int ALIAS_START = 112;
    private static final int ALIAS_OCTETS = 9;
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

    /**
     * Raw code for checking a destination that has the format
     */
    public int getDestinationCode(PresenceDestinationFormat format)
    {
        return switch(format)
        {
            case AT_PREFIXED -> getInt(AT_PREFIXED_CODE);
            case PLAIN -> getInt(PLAIN_CODE);
        };
    }

    /**
     * Check that applies to a plain destination
     */
    public PlainDestinationCheck getPlainDestinationCheck()
    {
        return PlainDestinationCheck.fromValue(getInt(PLAIN_CODE));
    }

    /**
     * Indicates that the radio can receive calls from other radios.  It rejects them when the code is zero.  This is a
     * candidate meaning.
     */
    public boolean isIncomingCallEnabled()
    {
        return getInt(PLAIN_CODE) != 0;
    }

    /**
     * Indicates if a group that isn't in the selected profile can be used from profile zero.  This is a candidate
     * meaning.
     */
    public boolean isProfileZeroFallbackEnabled()
    {
        return getInt(PROFILE_ZERO_FALLBACK) != 0;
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

    /**
     * Alias of the radio for alert and emergency requests, or an empty string
     */
    public String getAlias()
    {
        return getText(ALIAS_START, ALIAS_OCTETS);
    }

    /**
     * Raw alias, including any octets that follow the text
     */
    public String getBlock()
    {
        return getHex(ALIAS_START, ALIAS_OCTETS);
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
        return "Parameters[atPrefixedCode=" + getInt(AT_PREFIXED_CODE) + ", plainCode=" + getInt(PLAIN_CODE) +
            ", plainCheck=" + getPlainDestinationCheck() + ", incomingCalls=" + isIncomingCallEnabled() +
            ", profileZeroFallback=" + isProfileZeroFallbackEnabled() +
            ", prefix=" + getPrefix() + ", value=" + getValue() + ", word=" + getWord() +
            (getAlias().isEmpty() ? "" : ", alias=" + getAlias()) + ", block=" + getBlock() +
            ", flag=" + getFlag() + ", reference=" + getReference() + ", values=" + getValues() + "]";
    }
}
