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

package io.github.dsheirer.module.decode.hdlc;

import io.github.dsheirer.bits.BinaryMessage;

/**
 * HDLC framer for hard decision bits: detects the flags that delimit frames, removes the stuffed bits and checks the
 * frame check sequence (FCS).  The address, control and information fields belong to the protocol that HDLC carries, so
 * they're left to the protocol's own message classes.
 *
 * The line coding is removed ahead of the framer, for example with the NRZIDecoder.
 */
public class HdlcFramer
{
    private static final int FLAG = 0x7E;
    /* Seven or more consecutive ones abort the frame */
    private static final int ABORT = 0x7F;
    private static final int MAXIMUM_BITS = 4096;
    private static final int FCS_OCTETS = 2;
    private static final int NO_FRAME = -1;

    private final boolean[] mBits = new boolean[MAXIMUM_BITS];
    private final int[] mOctets = new int[MAXIMUM_BITS / 8];
    private final int mMinimumOctets;
    private int mRecentBits;
    private int mBitCount = NO_FRAME;

    /**
     * Constructs an instance
     * @param minimumOctets of a frame, including the two FCS octets.  Shorter frames are ignored.
     */
    public HdlcFramer(int minimumOctets)
    {
        if(minimumOctets <= FCS_OCTETS)
        {
            throw new IllegalArgumentException("Minimum octets must be more than the " + FCS_OCTETS + " FCS octets");
        }

        mMinimumOctets = minimumOctets;
    }

    /**
     * Discards any partial frame
     */
    public void reset()
    {
        mRecentBits = 0;
        mBitCount = NO_FRAME;
    }

    /**
     * Processes a bit
     * @param bit from the line decoder
     * @return frame that the bit completes, without the FCS and with each octet in most significant bit first order, or
     * null if the bit doesn't complete a frame that passes the FCS
     */
    public BinaryMessage process(boolean bit)
    {
        mRecentBits = ((mRecentBits << 1) | (bit ? 1 : 0)) & 0xFF;

        if(mRecentBits == FLAG)
        {
            //The first seven bits of the closing flag are already in the buffer
            int length = mBitCount - 7;
            mBitCount = 0;
            return length >= mMinimumOctets * 8 ? getFrame(length) : null;
        }

        if((mRecentBits & ABORT) == ABORT || mBitCount == MAXIMUM_BITS)
        {
            mBitCount = NO_FRAME;
        }
        else if(mBitCount != NO_FRAME)
        {
            mBits[mBitCount++] = bit;
        }

        return null;
    }

    /**
     * Removes the stuffed bits, checks the FCS and creates the frame
     * @param length of the content between the flags, in bits
     * @return frame or null
     */
    private BinaryMessage getFrame(int length)
    {
        int ones = 0;
        int bitCount = 0;
        int octet = 0;
        int crc = HdlcFCS.INITIAL;

        for(int x = 0; x < length; x++)
        {
            if(ones == 5)
            {
                if(mBits[x])
                {
                    return null;
                }

                ones = 0;
                continue;
            }

            ones = mBits[x] ? ones + 1 : 0;
            //Octets are transmitted least significant bit first
            octet = (octet >>> 1) | (mBits[x] ? 0x80 : 0);

            if(++bitCount % 8 == 0)
            {
                mOctets[bitCount / 8 - 1] = octet;
                crc = HdlcFCS.update(crc, octet);
            }
        }

        if(ones == 5 || bitCount % 8 != 0 || bitCount < mMinimumOctets * 8 || crc != HdlcFCS.RESIDUAL)
        {
            return null;
        }

        int octets = bitCount / 8 - FCS_OCTETS;
        BinaryMessage message = new BinaryMessage(octets * 8);

        for(int x = 0; x < octets; x++)
        {
            message.setByte(x * 8, (byte)mOctets[x]);
        }

        return message;
    }
}
