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
import io.github.dsheirer.module.decode.hdlc.HdlcFramer;
import io.github.dsheirer.module.decode.hdlc.NRZIDecoder;

/** Identifies the AIS or Bell 202 AX.25 content of HDLC frames. No packet contents are retained as result details. */
class HdlcDataFramer implements DataFramer
{
    /* Shortest frame to check, including the FCS */
    private static final int MINIMUM_FRAME_OCTETS = 9;
    private final boolean mAis;
    private final NRZIDecoder mLineDecoder = new NRZIDecoder();
    private final HdlcFramer mFramer = new HdlcFramer(MINIMUM_FRAME_OCTETS);
    private int[] mOctets;

    HdlcDataFramer(boolean ais)
    {
        mAis = ais;
    }

    @Override
    public String receive(int symbol)
    {
        BinaryMessage frame = mFramer.process(mLineDecoder.decode(symbol != 0));

        if(frame == null)
        {
            return null;
        }

        int bytes = frame.size() / 8;
        mOctets = new int[bytes];

        for(int x = 0; x < bytes; x++)
        {
            mOctets[x] = frame.getByte(x * 8) & 0xFF;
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
