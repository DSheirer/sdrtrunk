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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.bits.BinaryMessage;

/** NRZI and HDLC common to AIS, DGPS and Bell 202 AX.25. No packet contents are retained as result details. */
class HdlcFramer implements DataFramer
{
    private final boolean mAis;
    private final boolean[] mRaw = new boolean[4096];
    private final int[] mOctets = new int[512];
    private final DgpsAssembler mDgps;
    private boolean mPrevious;
    private boolean mTwoBack;
    private int mShift;
    private int mCount = -1;

    HdlcFramer(boolean ais)
    {
        mAis = ais;
        mDgps = null;
    }

    HdlcFramer(DgpsAssembler dgps)
    {
        mAis = false;
        mDgps = dgps;
    }

    @Override
    public String receive(int symbol)
    {
        boolean mark = symbol != 0;
        //DGPS compares levels two symbols apart, independent of discriminator polarity.
        boolean bit = mark == (mDgps == null ? mPrevious : mTwoBack);
        mTwoBack = mPrevious;
        mPrevious = mark;
        mShift = ((mShift << 1) | (bit ? 1 : 0)) & 255;

        if(mShift == 0x7E)
        {
            //The first seven bits of the closing flag are already in the buffer.
            int length = mCount - 7;
            mCount = 0;
            return length >= 72 ? checkFrame(length) : null;
        }

        if((mShift & 127) == 127 || mCount == mRaw.length)
        {
            mCount = -1;
        }
        else if(mCount >= 0)
        {
            mRaw[mCount++] = bit;
        }
        return null;
    }

    private String checkFrame(int length)
    {
        int ones = 0;
        int bits = 0;
        int value = 0;
        int crc = 0xFFFF;

        for(int x = 0; x < length; x++)
        {
            if(ones == 5)
            {
                if(mRaw[x])
                {
                    return null;
                }
                ones = 0;
                continue;
            }

            ones = mRaw[x] ? ones + 1 : 0;
            value = (value >>> 1) | (mRaw[x] ? 128 : 0);

            if(++bits % 8 == 0)
            {
                mOctets[bits / 8 - 1] = value;
                crc = DataFramer.updateCrc(crc, value);
            }
        }

        if(ones == 5 || bits % 8 != 0 || crc != 0xF0B8)
        {
            return null;
        }

        int bytes = bits / 8 - 2;
        if(mDgps != null)
        {
            BinaryMessage message = new BinaryMessage(bytes * 8);
            for(int i = 0; i < bytes; i++)
            {
                message.setByte(i * 8, (byte)mOctets[i]);
            }
            return mDgps.decode(message);
        }
        return mAis ? ais(bytes) : ax25(bytes);
    }

    private String ais(int bytes)
    {
        int type = mOctets[0] >>> 2;
        if(bytes < 9 || bytes > 126 || type < 1 || type > 27)
        {
            return null;
        }

        //Check the lengths of common fixed-size ITU-R M.1371 messages.
        int expected = switch(type)
        {
            case 1, 2, 3, 4, 9, 11, 18, 22 -> 21;
            case 5 -> 53;
            case 10 -> 9;
            case 19 -> 39;
            case 23 -> 20;
            case 27 -> 12;
            default -> bytes;
        };
        return bytes == expected ? "HDLC, valid FCS, AIS type " + type : null;
    }

    private String ax25(int bytes)
    {
        //The destination, source and up to eight repeaters each have six shifted ASCII characters
        //and a seventh byte whose low bit terminates the address list.
        for(int start = 0; start < 70 && start + 7 < bytes; start += 7)
        {
            for(int x = start; x < start + 6; x++)
            {
                int c = mOctets[x] >>> 1;
                if((mOctets[x] & 1) != 0 || !(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' ||
                    c == ' ' && x > start))
                {
                    return null;
                }
            }

            if((mOctets[start + 6] & 1) != 0)
            {
                if(start == 0)
                {
                    return null;
                }

                int control = start + 7;
                if(control + 2 < bytes && mOctets[control] == 0x03 && mOctets[control + 1] == 0xF0 &&
                    isAprs(control + 2, bytes))
                {
                    return DataCandidate.APRS;
                }
                return "AX.25 HDLC, valid FCS";
            }
        }
        return null;
    }

    private boolean isAprs(int info, int end)
    {
        int size = end - info;
        boolean aprsDestination = mOctets[0] == ('A' << 1) && mOctets[1] == ('P' << 1);
        return switch(mOctets[info])
        {
            case '!', '=', '/', '@' -> {
                int start = info + (mOctets[info] == '/' || mOctets[info] == '@' ? 8 : 1);
                boolean position = start + 19 <= end && mOctets[start + 4] == '.' &&
                    (mOctets[start + 7] == 'N' || mOctets[start + 7] == 'S') && mOctets[start + 14] == '.' &&
                    (mOctets[start + 17] == 'E' || mOctets[start + 17] == 'W');
                yield position || (aprsDestination && start + 13 <= end);
            }
            case ':' -> size >= 12 && mOctets[info + 10] == ':';
            case 0x27, 0x60 -> size >= 9; //Mic-E
            case '>', '_', ';', ')', '?', '$', '}', 'T' -> aprsDestination && size > 1;
            default -> false;
        };
    }
}
