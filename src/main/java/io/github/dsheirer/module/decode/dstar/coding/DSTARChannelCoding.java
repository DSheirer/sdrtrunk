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

package io.github.dsheirer.module.decode.dstar.coding;

import java.util.Arrays;

/**
 * D-STAR radio header channel coding and the scrambler and CRC that the header and the slow data use.
 *
 * The 41 byte header is sent least significant bit first, followed by two tail bits.  It's rate 1/2 convolutional coded
 * (constraint length 3, generators 1+D+D^2 then 1+D^2) to 660 bits, interleaved and scrambled.
 */
public class DSTARChannelCoding
{
    public static final int HEADER_BYTES = 41;
    public static final int HEADER_CODED_LENGTH = 660;
    private static final int HEADER_CRC_BYTES = 39;
    private static final int HEADER_BITS = HEADER_BYTES * 8;
    private static final int HEADER_BITS_WITH_TAIL = HEADER_CODED_LENGTH / 2;
    private static final int INTERLEAVE_COLUMNS = 24;
    private static final int STATES = 4;
    /**
     * Scrambler sequence as bytes, least significant bit first, for the slow data, which restarts it at each frame.
     */
    private static final int[] SLOW_DATA_SCRAMBLER = {0x70, 0x4F, 0x93};
    /**
     * Index of the coded bit that each transmitted bit carries
     */
    private static final int[] INTERLEAVE = new int[HEADER_CODED_LENGTH];
    private static final boolean[] SCRAMBLER = createScramblerSequence(HEADER_CODED_LENGTH);

    static
    {
        //Coded bits are written by row to a matrix of 24 columns and transmitted by column
        int index = 0;

        for(int column = 0; column < INTERLEAVE_COLUMNS; column++)
        {
            for(int bit = column; bit < HEADER_CODED_LENGTH; bit += INTERLEAVE_COLUMNS)
            {
                INTERLEAVE[index++] = bit;
            }
        }
    }

    private DSTARChannelCoding()
    {
    }

    /**
     * Decoded header
     * @param data header bytes, including the CRC
     * @param bitErrors corrected by the convolutional code
     * @param valid true if the CRC passes
     */
    public record Header(byte[] data, int bitErrors, boolean valid) {}

    /**
     * Creates the scrambler sequence: x^7 + x^4 + 1, starting from all ones.
     */
    static boolean[] createScramblerSequence(int length)
    {
        boolean[] sequence = new boolean[length];
        int register = 0x7F;

        for(int x = 0; x < length; x++)
        {
            int bit = ((register >> 6) ^ (register >> 3)) & 1;
            register = ((register << 1) | bit) & 0x7F;
            sequence[x] = bit == 1;
        }

        return sequence;
    }

    /**
     * Decodes the transmitted header bits.
     * @param symbols 660 soft bits in transmitted order, positive for a one, where the magnitude is the reliability
     * @return decoded header
     */
    public static Header decodeHeader(float[] symbols)
    {
        float[] coded = new float[HEADER_CODED_LENGTH];

        for(int x = 0; x < HEADER_CODED_LENGTH; x++)
        {
            coded[INTERLEAVE[x]] = SCRAMBLER[x] ? -symbols[x] : symbols[x];
        }

        byte[] data = decodeConvolutional(coded);
        boolean[] transmitted = encodeHeader(data);
        int errors = 0;

        for(int x = 0; x < HEADER_CODED_LENGTH; x++)
        {
            if(transmitted[x] != (symbols[x] >= 0))
            {
                errors++;
            }
        }

        return new Header(data, errors, isHeaderValid(data));
    }

    /**
     * Encodes the header as transmitted.
     * @param data header bytes, including the CRC
     * @return 660 bits in transmitted order
     */
    public static boolean[] encodeHeader(byte[] data)
    {
        boolean[] coded = new boolean[HEADER_CODED_LENGTH];
        int state = 0;

        for(int x = 0; x < HEADER_BITS_WITH_TAIL; x++)
        {
            int bit = x < HEADER_BITS ? (data[x / 8] >> (x % 8)) & 1 : 0;
            coded[x * 2] = getFirstOutput(state, bit);
            coded[x * 2 + 1] = getSecondOutput(state, bit);
            state = getNextState(state, bit);
        }

        boolean[] transmitted = new boolean[HEADER_CODED_LENGTH];

        for(int x = 0; x < HEADER_CODED_LENGTH; x++)
        {
            transmitted[x] = coded[INTERLEAVE[x]] ^ SCRAMBLER[x];
        }

        return transmitted;
    }

    //The encoder state is the previous input bit (bit 0) and the one before it (bit 1)
    private static int getNextState(int state, int bit)
    {
        return ((state << 1) | bit) & (STATES - 1);
    }

    private static boolean getFirstOutput(int state, int bit)
    {
        return (Integer.bitCount(state) + bit) % 2 == 1;
    }

    private static boolean getSecondOutput(int state, int bit)
    {
        return ((state >> 1) ^ bit) == 1;
    }

    /**
     * Viterbi decoder for the coded header.
     */
    private static byte[] decodeConvolutional(float[] coded)
    {
        float[] metrics = {0, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        int[][] previousStates = new int[HEADER_BITS_WITH_TAIL][STATES];

        for(int x = 0; x < HEADER_BITS_WITH_TAIL; x++)
        {
            float[] next = new float[STATES];
            Arrays.fill(next, Float.NEGATIVE_INFINITY);

            for(int state = 0; state < STATES; state++)
            {
                for(int bit = 0; bit <= 1; bit++)
                {
                    float metric = metrics[state] +
                        (getFirstOutput(state, bit) ? coded[x * 2] : -coded[x * 2]) +
                        (getSecondOutput(state, bit) ? coded[x * 2 + 1] : -coded[x * 2 + 1]);
                    int nextState = getNextState(state, bit);

                    if(metric > next[nextState])
                    {
                        next[nextState] = metric;
                        previousStates[x][nextState] = state;
                    }
                }
            }

            metrics = next;
        }

        //The tail bits return the encoder to state zero.  The low bit of each state is the bit that led to it.
        byte[] data = new byte[HEADER_BYTES];
        int state = 0;

        for(int x = HEADER_BITS_WITH_TAIL - 1; x >= 0; x--)
        {
            if(x < HEADER_BITS && (state & 1) == 1)
            {
                data[x / 8] |= (byte)(1 << (x % 8));
            }

            state = previousStates[x][state];
        }

        return data;
    }

    /**
     * Calculates the CRC (CCITT, reflected, inverted).
     * @param data to check
     * @param offset of the first byte
     * @param length in bytes
     */
    public static int getCRC(byte[] data, int offset, int length)
    {
        int crc = 0xFFFF;

        for(int x = offset; x < offset + length; x++)
        {
            crc ^= data[x] & 0xFF;

            for(int bit = 0; bit < 8; bit++)
            {
                crc = (crc & 1) == 1 ? (crc >> 1) ^ 0x8408 : crc >> 1;
            }
        }

        return ~crc & 0xFFFF;
    }

    /**
     * Indicates if the header CRC, sent low byte first, is correct.
     */
    public static boolean isHeaderValid(byte[] header)
    {
        int crc = (header[HEADER_CRC_BYTES] & 0xFF) | ((header[HEADER_CRC_BYTES + 1] & 0xFF) << 8);
        return crc == getCRC(header, 0, HEADER_CRC_BYTES);
    }

    /**
     * Scrambles or descrambles the three slow data bytes of a voice frame.
     */
    public static byte[] scrambleSlowData(byte[] data)
    {
        byte[] scrambled = new byte[SLOW_DATA_SCRAMBLER.length];

        for(int x = 0; x < scrambled.length; x++)
        {
            scrambled[x] = (byte)(data[x] ^ SLOW_DATA_SCRAMBLER[x]);
        }

        return scrambled;
    }
}
