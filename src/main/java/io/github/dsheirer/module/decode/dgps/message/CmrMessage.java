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

package io.github.dsheirer.module.decode.dgps.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;

/** CMR envelope including STX, status, type, payload length, payload, checksum and ETX. */
public abstract class CmrMessage
{
    private static final IntField OCTET = IntField.length8(0);
    private static final IntField TYPE = IntField.length8(16);
    private static final IntField LENGTH = IntField.length8(24);
    private static final int OVERHEAD = 48;
    protected final BinaryMessage mMessage;

    protected CmrMessage(BinaryMessage message)
    {
        mMessage = message;
    }

    public BinaryMessage getMessage()
    {
        return mMessage;
    }

    public int getType()
    {
        return mMessage.getInt(TYPE);
    }

    static CmrMessage parse(BinaryMessage frame, int offset)
    {
        if(offset + OVERHEAD > frame.size() || frame.getInt(OCTET, offset) != 2)
        {
            return null;
        }
        int length = frame.getInt(LENGTH, offset);
        int end = offset + OVERHEAD + length * 8;
        if(end > frame.size() || frame.getInt(OCTET, end - 8) != 3)
        {
            return null;
        }

        int sum = 0;
        for(int bit = offset + 8; bit < end - 16; bit += 8)
        {
            sum += frame.getInt(OCTET, bit);
        }
        if((sum & 255) != frame.getInt(OCTET, end - 16))
        {
            return null;
        }

        BinaryMessage message = frame.getSubMessage(offset, end);
        return switch(message.getInt(TYPE))
        {
            case 0x93 -> length >= 2 ? new CmrObservation(message) : null;
            case 0x94 -> length >= 4 ? new CmrPlusPage(message) : null;
            case 0x98 -> length >= 1 ? new CmrType98(message) : null;
            default -> null;
        };
    }
}
