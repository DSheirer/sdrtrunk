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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Creates outbound signalling words for tests, as the control channel sends them.
 */
public class Words
{
    public static final int SYNC = 0xAC;
    public static final int SYNC_LENGTH = 8;
    private static final int INFORMATION_LENGTH = 38;
    private static final int DATA_LENGTH = 27;
    private static final int CHECKSUM_LENGTH = 10;
    private static final int ADDRESS_MASK = 0xCC38;
    private static final int COMMAND_MASK = 0x0D5;

    /**
     * Creates the 38 information bits of a word: the masked data bits and the inverted checksum.
     */
    public static boolean[] information(int address, boolean group, int command)
    {
        boolean[] information = new boolean[INFORMATION_LENGTH];
        int maskedAddress = address ^ ADDRESS_MASK;
        int maskedCommand = command ^ COMMAND_MASK;

        for(int x = 0; x < 16; x++)
        {
            information[x] = ((maskedAddress >> (15 - x)) & 1) == 1;
        }

        information[16] = !group;

        for(int x = 0; x < 10; x++)
        {
            information[17 + x] = ((maskedCommand >> (9 - x)) & 1) == 1;
        }

        int checksum = 0x393;
        int operand = 0x36E;

        for(int x = 0; x < DATA_LENGTH; x++)
        {
            operand = (operand & 1) == 1 ? (operand >> 1) ^ 0x225 : operand >> 1;

            if(information[x])
            {
                checksum ^= operand;
            }
        }

        for(int x = 0; x < CHECKSUM_LENGTH; x++)
        {
            information[DATA_LENGTH + x] = ((checksum >> (CHECKSUM_LENGTH - 1 - x)) & 1) == 0;
        }

        return information;
    }

    /**
     * Checksum bits of a word as the control channel sends them
     */
    public static int checksumBits(int address, boolean group, int command)
    {
        boolean[] information = information(address, group, command);
        int value = 0;

        for(int x = 0; x < CHECKSUM_LENGTH; x++)
        {
            value = (value << 1) | (information[DATA_LENGTH + x] ? 1 : 0);
        }

        return value;
    }

    /**
     * Creates the 76-bit frame of a word: each information bit followed by a parity bit, interleaved.
     */
    public static CorrectedBinaryMessage frame(int address, boolean group, int command)
    {
        boolean[] information = information(address, group, command);
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(OutboundSignallingWord.FRAME_LENGTH);

        for(int x = 0; x < INFORMATION_LENGTH; x++)
        {
            boolean parity = x == 0 ? information[0] : information[x] ^ information[x - 1];

            if(information[x])
            {
                frame.set(index(2 * x));
            }

            if(parity)
            {
                frame.set(index(2 * x + 1));
            }
        }

        return frame;
    }

    /**
     * Index in the frame of a bit of the information and parity sequence
     */
    public static int index(int bit)
    {
        return (bit % 4) * 19 + (bit / 4);
    }

    /**
     * Creates a word.
     */
    public static OutboundSignallingWord word(int address, boolean group, int command)
    {
        return new OutboundSignallingWord(frame(address, group, command));
    }

    /**
     * Creates the bits of a word as sent: the sync pattern and the frame.
     */
    public static boolean[] bits(int address, boolean group, int command)
    {
        CorrectedBinaryMessage frame = frame(address, group, command);
        boolean[] bits = new boolean[SYNC_LENGTH + OutboundSignallingWord.FRAME_LENGTH];

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            bits[x] = ((SYNC >> (SYNC_LENGTH - 1 - x)) & 1) == 1;
        }

        for(int x = 0; x < OutboundSignallingWord.FRAME_LENGTH; x++)
        {
            bits[SYNC_LENGTH + x] = frame.get(x);
        }

        return bits;
    }
}
