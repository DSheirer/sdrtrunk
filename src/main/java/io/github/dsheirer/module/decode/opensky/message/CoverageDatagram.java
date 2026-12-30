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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.OptionalInt;

/** Coverage report, service 47 00. Field meanings within the coverage report remain unconfirmed. */
public final class CoverageDatagram extends LinkMessage
{
    public enum Format
    {
        STANDARD(18, false), EXTENDED(21, true);

        private final int mWords;
        private final boolean mTrailer;

        Format(int words, boolean trailer)
        {
            mWords = words;
            mTrailer = trailer;
        }

        private int payloadLength()
        {
            return 6 + Short.BYTES + mWords * Integer.BYTES + (mTrailer ? 1 : 0);
        }
    }

    private final Format mFormat;
    private final ByteBuffer mBody;

    private CoverageDatagram(byte[] data, int offset, Format format)
    {
        super(new CorrectedBinaryMessage(BinaryMessage.from(data)));
        mFormat = format;
        mBody = ByteBuffer.wrap(getMessage().getBytes(), offset, data.length - offset).slice()
            .order(ByteOrder.LITTLE_ENDIAN);
    }

    /** Only called for complete unfragmented UDP payloads. */
    static CoverageDatagram parse(byte[] data, int offset)
    {
        int length = data.length - offset;
        if(length >= 6 && data[offset] == 0 && data[offset + 1] == 0 && data[offset + 2] == 0 &&
            data[offset + 3] == 0 && data[offset + 4] == 0x47 && data[offset + 5] == 0)
        {
            for(Format format: Format.values())
            {
                if(length == format.payloadLength())
                {
                    return new CoverageDatagram(data, offset + 6, format);
                }
            }
        }
        return null;
    }

    public Format getFormat()
    {
        return mFormat;
    }

    public int getHeaderValue()
    {
        return Short.toUnsignedInt(mBody.getShort(0));
    }

    public int getWordCount()
    {
        return mFormat.mWords;
    }

    public long getUnsignedWord(int index)
    {
        return Integer.toUnsignedLong(mBody.getInt(Short.BYTES + Integer.BYTES * Objects.checkIndex(index, getWordCount())));
    }

    public OptionalInt getTrailer()
    {
        return mFormat.mTrailer ? OptionalInt.of(Byte.toUnsignedInt(mBody.get(mBody.limit() - 1))) : OptionalInt.empty();
    }

    @Override
    public String toString()
    {
        return "UDP COVERAGE " + mFormat + " HEADER:" + getHeaderValue() + " WORDS:" + getWordCount() +
            (mFormat.mTrailer ? " TRAILER:" + getTrailer().getAsInt() : "") + " RAW:" + getMessage().toHexString();
    }
}
