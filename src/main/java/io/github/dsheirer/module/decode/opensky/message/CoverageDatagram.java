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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * Coverage report, service 47 00.  Field meanings within the coverage report remain unconfirmed.  The fields are relative
 * to the UDP payload.
 */
public final class CoverageDatagram extends LinkMessage
{
    private static final IntField PREFIX = IntField.length32(0);
    private static final IntField SERVICE = IntField.length16(32);
    private static final int SERVICE_COVERAGE = 0x4700;
    private static final FragmentedIntField HEADER_VALUE = littleEndian16(48);
    private static final FragmentedIntField WORD = littleEndian32(64);
    private static final int WORDS_OCTET = 8;
    private static final IntField TRAILER = IntField.length8(64);
    private final int mOffset;

    /**
     * Format of the report, which is identified by its length
     */
    public enum Format
    {
        STANDARD(18, false),
        EXTENDED(21, true),
        UNKNOWN(0, false);

        private final int mWords;
        private final boolean mTrailer;

        Format(int words, boolean trailer)
        {
            mWords = words;
            mTrailer = trailer;
        }

        private static Format fromLength(int octets)
        {
            for(Format format: values())
            {
                if(format != UNKNOWN && octets == WORDS_OCTET + 4 * format.mWords + (format.mTrailer ? 1 : 0))
                {
                    return format;
                }
            }

            return UNKNOWN;
        }
    }

    CoverageDatagram(CorrectedBinaryMessage message, int offset)
    {
        super(message);
        mOffset = offset;
    }

    /**
     * Indicates if the UDP payload is a coverage report
     * @param offset to the first bit of the payload
     */
    static boolean isValid(CorrectedBinaryMessage message, int offset)
    {
        return getFormat(message, offset) != Format.UNKNOWN && message.getInt(PREFIX, offset) == 0 &&
            message.getInt(SERVICE, offset) == SERVICE_COVERAGE;
    }

    private static Format getFormat(CorrectedBinaryMessage message, int offset)
    {
        return Format.fromLength(getOctets(message) - offset / 8);
    }

    public Format getFormat()
    {
        return getFormat(getMessage(), mOffset);
    }

    public int getHeaderValue()
    {
        return getMessage().getInt(HEADER_VALUE, mOffset);
    }

    public int getWordCount()
    {
        return getFormat().mWords;
    }

    public long getUnsignedWord(int index)
    {
        return Integer.toUnsignedLong(getMessage().getInt(WORD,
            mOffset + 32 * Objects.checkIndex(index, getWordCount())));
    }

    /**
     * Octet that follows the words, in the extended format
     */
    public OptionalInt getTrailer()
    {
        return getFormat().mTrailer ? OptionalInt.of(getMessage().getInt(TRAILER, mOffset + 32 * getWordCount())) :
            OptionalInt.empty();
    }

    @Override
    public String toString()
    {
        return "UDP COVERAGE " + getFormat() + " HEADER:" + getHeaderValue() + " WORDS:" + getWordCount() +
            (getTrailer().isPresent() ? " TRAILER:" + getTrailer().getAsInt() : "") + " RAW:" +
            getMessage().toHexString();
    }
}
