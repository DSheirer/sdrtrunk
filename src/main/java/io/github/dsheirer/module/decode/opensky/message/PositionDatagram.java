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
 * Position report sent with UDP, with an optional source octet.  The fields are relative to the UDP payload.
 */
public final class PositionDatagram extends LinkMessage
{
    private static final IntField PREFIX = IntField.length32(0);
    private static final IntField SERVICE = IntField.length16(32);
    private static final int SERVICE_POSITION = 0x4141;
    private static final int SERVICE_POSITION_WITH_SOURCE = 0x4142;
    private static final IntField SOURCE = IntField.length8(48);
    private static final int RECORD_OCTET = 6;
    private static final int SOURCE_RECORD_OCTET = 7;
    private final int mOffset;

    public enum Source
    {
        UNSPECIFIED, PRIMARY, SECONDARY, SITE, UNKNOWN;

        static Source fromValue(int value)
        {
            return switch(value)
            {
                case -1 -> UNSPECIFIED;
                case 1 -> PRIMARY;
                case 2 -> SECONDARY;
                case 3 -> SITE;
                default -> UNKNOWN;
            };
        }
    }

    PositionDatagram(CorrectedBinaryMessage message, int offset)
    {
        super(message);
        mOffset = offset;
    }

    /**
     * Indicates if the UDP payload is a position report
     * @param offset to the first bit of the payload
     */
    static boolean isValid(CorrectedBinaryMessage message, int offset)
    {
        int octets = getOctets(message) - offset / 8;

        if(octets < RECORD_OCTET || message.getInt(PREFIX, offset) != 0)
        {
            return false;
        }

        return switch(message.getInt(SERVICE, offset))
        {
            case SERVICE_POSITION -> octets == RECORD_OCTET + PositionRecord.LENGTH;
            case SERVICE_POSITION_WITH_SOURCE -> octets == SOURCE_RECORD_OCTET + PositionRecord.LENGTH;
            default -> false;
        };
    }

    private boolean hasSource()
    {
        return getMessage().getInt(SERVICE, mOffset) == SERVICE_POSITION_WITH_SOURCE;
    }

    /** Raw source, or -1 for the short format, which has no source octet. */
    private int getSourceCode()
    {
        return hasSource() ? getMessage().getInt(SOURCE, mOffset) : -1;
    }

    /** Source of the position. The short format has no source octet. */
    public Source getSource()
    {
        return Source.fromValue(getSourceCode());
    }

    public PositionRecord getPositionRecord()
    {
        return new PositionRecord(getMessage(), mOffset + 8 * (hasSource() ? SOURCE_RECORD_OCTET : RECORD_OCTET));
    }

    @Override
    public String toString()
    {
        Source source = getSource();
        return "UDP POSITION SOURCE:" + (source == Source.UNKNOWN ? "UNKNOWN(" + getSourceCode() + ")" : source) +
            getPositionRecord().describe(source == Source.UNSPECIFIED, source == Source.SITE) + " RAW:" +
            getMessage().toHexString();
    }
}
