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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.charset.StandardCharsets;

/**
 * Access to the octets of a work order packet
 */
class WorkOrderData
{
    private final CorrectedBinaryMessage mMessage;
    private final int mOffset;

    WorkOrderData(CorrectedBinaryMessage message, int offset)
    {
        mMessage = message;
        mOffset = offset;
    }

    /** Count of octets, that can include padding after the packet */
    int size()
    {
        return Math.max(0, (mMessage.size() - mOffset) / 8);
    }

    /**
     * Big endian value
     * @param start octet
     * @param length in octets, 1 to 4
     */
    int getInt(int start, int length)
    {
        int bit = mOffset + start * 8;
        return mMessage.getInt(bit, bit + length * 8 - 1);
    }

    /** Text without the zeros that pad the end */
    String getText(int start, int length)
    {
        byte[] octets = new byte[length];

        for(int x = 0; x < length; x++)
        {
            octets[x] = (byte)getInt(start + x, 1);
        }

        int end = length;

        while(end > 0 && octets[end - 1] == 0)
        {
            end--;
        }

        return new String(octets, 0, end, StandardCharsets.ISO_8859_1);
    }
}
