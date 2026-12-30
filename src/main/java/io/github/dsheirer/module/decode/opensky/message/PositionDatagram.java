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

/** Position report sent with UDP, with an optional source octet. */
public final class PositionDatagram extends LinkMessage
{
    public enum Source
    {
        UNSPECIFIED, PRIMARY, SECONDARY, SITE, UNKNOWN
    }

    private final int mSource;
    private final PositionRecord mRecord;

    private PositionDatagram(byte[] data, int body, int source)
    {
        super(new CorrectedBinaryMessage(BinaryMessage.from(data)));
        mSource = source;
        mRecord = new PositionRecord(getMessage().getBytes(), body);
    }

    /** Called only after the complete IPv4 and UDP lengths have been validated. */
    static PositionDatagram parse(byte[] data, int offset)
    {
        int length = data.length - offset;
        if(length < 6 || data[offset] != 0 || data[offset + 1] != 0 || data[offset + 2] != 0 ||
            data[offset + 3] != 0 || data[offset + 4] != 0x41)
        {
            return null;
        }

        if(data[offset + 5] == 0x41 && length == 6 + PositionRecord.LENGTH)
        {
            return new PositionDatagram(data, offset + 6, -1);
        }
        if(data[offset + 5] == 0x42 && length == 7 + PositionRecord.LENGTH)
        {
            return new PositionDatagram(data, offset + 7, Byte.toUnsignedInt(data[offset + 6]));
        }
        return null;
    }

    /** Source of the position. The short format has no source octet. */
    public Source getSource()
    {
        return switch(mSource)
        {
            case -1 -> Source.UNSPECIFIED;
            case 1 -> Source.PRIMARY;
            case 2 -> Source.SECONDARY;
            case 3 -> Source.SITE;
            default -> Source.UNKNOWN;
        };
    }

    public PositionRecord getPositionRecord()
    {
        return mRecord;
    }

    @Override
    public String toString()
    {
        String source = getSource() == Source.UNKNOWN ? "UNKNOWN(" + mSource + ")" : getSource().toString();
        return "UDP POSITION SOURCE:" + source + mRecord.describe(getSource() == Source.UNSPECIFIED, getSource() == Source.SITE) +
            " RAW:" + getMessage().toHexString();
    }
}
