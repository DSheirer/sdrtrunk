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

/**
 * Message in the information field of a data link frame.  The fields are as observed on the DART system.  Site
 * broadcasts send the least significant octet of a number first, and the other messages send it last.
 */
public abstract class OpenSkyLinkMessage
{
    private static final IntField OCTET = IntField.length8(0);
    private static final int MAX_TEI_OCTETS = 4;
    private final CorrectedBinaryMessage mMessage;

    /**
     * Constructs an instance
     * @param message with the information field
     */
    protected OpenSkyLinkMessage(CorrectedBinaryMessage message)
    {
        mMessage = message;
    }

    /**
     * Field of two octets with the least significant octet first
     * @param start bit
     */
    protected static FragmentedIntField littleEndian16(int start)
    {
        return littleEndian(start, 2);
    }

    /**
     * Field of four octets with the least significant octet first
     * @param start bit
     */
    protected static FragmentedIntField littleEndian32(int start)
    {
        return littleEndian(start, 4);
    }

    private static FragmentedIntField littleEndian(int start, int octets)
    {
        int[] indices = new int[8 * octets];

        for(int x = 0; x < indices.length; x++)
        {
            indices[x] = start + 8 * (octets - 1 - x / 8) + x % 8;
        }

        return FragmentedIntField.of(indices);
    }

    /**
     * Information field of the frame
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * Number of octets in the message
     */
    protected static int getOctets(CorrectedBinaryMessage message)
    {
        return message.size() / 8;
    }

    /**
     * Value of an octet
     * @param octet index
     */
    protected static int getOctet(CorrectedBinaryMessage message, int octet)
    {
        return message.getInt(OCTET, 8 * octet);
    }

    /**
     * Octets that a temporary equipment identifier (TEI) uses: the low bit of the last octet is set.
     * @param octet index of the first octet
     * @return length, or -1 if the message ends first or the identifier is too long
     */
    protected static int getTeiLength(CorrectedBinaryMessage message, int octet)
    {
        for(int x = 0; x < MAX_TEI_OCTETS && octet + x < getOctets(message); x++)
        {
            if((getOctet(message, octet + x) & 1) == 1)
            {
                return x + 1;
            }
        }

        return -1;
    }

    /**
     * Temporary equipment identifier: six bits in the first octet, and seven in each octet that follows
     * @param octet index of the first octet
     */
    protected static int getTei(CorrectedBinaryMessage message, int octet)
    {
        int tei = getOctet(message, octet) >>> 2;

        for(int x = 1; x < getTeiLength(message, octet); x++)
        {
            tei = tei << 7 | getOctet(message, octet + x) >>> 1;
        }

        return tei;
    }
}
