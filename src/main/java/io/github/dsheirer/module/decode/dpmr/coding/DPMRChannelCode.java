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

package io.github.dsheirer.module.decode.dpmr.coding;

/**
 * dPMR channel codes (clause 6.1.5, table 6.1): the 24-bit sequences that identify a radio channel or system.  The code
 * is carried between MI0 and MI1 of a message frame and at the start of payload frames 2 and 4 of a superframe.
 */
public class DPMRChannelCode
{
    private static final int[] CODES = {
        0x575F77, 0x577577, 0x57DD75, 0x57F775, 0x55577D, 0x557D7D, 0x55D57F, 0x55FF7F,
        0x5F555F, 0x5F7F5F, 0x5FD75D, 0x5FFD5D, 0x5D5D55, 0x5D7755, 0x5DDF57, 0x5DF557,
        0x775DD7, 0x7777D7, 0x77DFD5, 0x77F5D5, 0x7555DD, 0x757FDD, 0x75D7DF, 0x75FDDF,
        0x7F57FF, 0x7F7DFF, 0x7FD5FD, 0x7FFFFD, 0x7D5FF5, 0x7D75F5, 0x7DDDF7, 0x7DF7F7,
        0xD755F7, 0xD77FF7, 0xD7D7F5, 0xD7FDF5, 0xD55DFD, 0xD577FD, 0xD5DFFF, 0xD5F5FF,
        0xDF5FDF, 0xDF75DF, 0xDFDDDD, 0xDFF7DD, 0xDD57D5, 0xDD7DD5, 0xDDD5D7, 0xDDFFD7,
        0xF75757, 0xF77D57, 0xF7D555, 0xF7FF55, 0xF55F5D, 0xF5755D, 0xF5DD5F, 0xF5F75F,
        0xFF5D7F, 0xFF777F, 0xFFDF7D, 0xFFF57D, 0xFD5575, 0xFD7F75, 0xFDD777, 0xFDFD77};
    private static final int MAXIMUM_BIT_ERRORS = 3;

    private DPMRChannelCode()
    {
        //Static utility class
    }

    /**
     * Channel code number (0 - 63) for the received 24-bit sequence.
     * @param value received 24-bit sequence
     * @return code number, or -1 when no code is within the bit error threshold.
     */
    public static int getCodeNumber(int value)
    {
        int best = -1;
        int bestErrors = MAXIMUM_BIT_ERRORS + 1;

        for(int x = 0; x < CODES.length; x++)
        {
            int errors = Integer.bitCount(CODES[x] ^ (value & 0xFFFFFF));

            if(errors < bestErrors)
            {
                bestErrors = errors;
                best = x;
            }
        }

        return best;
    }

    /**
     * 24-bit sequence for the channel code number.
     */
    public static int getSequence(int codeNumber)
    {
        return CODES[codeNumber & 0x3F];
    }

    /**
     * Channel code number that Mode 1 and Mode 2 systems derive from the channel frequency (clause 6.1.5.1) when a code
     * isn't programmed for the channel.
     * @param frequency of the channel in Hertz
     * @param raster6250 true for a 6.25 kHz channel raster or false for a 12.5 kHz raster
     * @return channel code number
     */
    public static int fromFrequency(long frequency, boolean raster6250)
    {
        //CC = 64 x (f modulo 0.4 MHz) [- 0.5 for 6.25 kHz rasters], calculated in units of 6.25 kHz to avoid rounding.
        long steps = frequency / 3125;
        long modulo = steps % 128;

        if(raster6250)
        {
            return (int)((modulo - 1) / 2) & 0x3F;
        }

        return (int)(modulo / 2) & 0x3F;
    }
}
