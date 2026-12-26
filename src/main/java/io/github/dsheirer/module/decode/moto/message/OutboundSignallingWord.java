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
import io.github.dsheirer.bits.IntField;

/**
 * Motorola Type II outbound signalling word (OSW): the unit of the control channel.  A control channel message is one,
 * two or three of these.
 *
 * A word is sent as an 8-bit sync pattern and a frame of 76 interleaved bits.  The frame carries 38 information bits,
 * each followed by a parity bit: 16 address bits, a group flag, 10 command bits, a 10-bit checksum and one unused bit.
 * This class removes the interleaving, corrects errors with the parity bits, tests the checksum and removes the mask
 * that the address, group flag and command are sent with.
 *
 * The frame layout, checksum and mask are from OP25 rx_smartnet.cc (boatbod/op25).
 */
public class OutboundSignallingWord
{
    /**
     * Length in bits of the frame that follows the sync pattern
     */
    public static final int FRAME_LENGTH = 76;
    private static final int INFORMATION_LENGTH = 38;
    private static final int DATA_LENGTH = 27;
    private static final int INTERLEAVE_COLUMNS = 4;
    private static final int INTERLEAVE_ROWS = 19;
    private static final IntField ADDRESS = IntField.length16(0);
    private static final int GROUP_FLAG = 16;
    private static final IntField COMMAND = IntField.length10(17);
    private static final IntField CHECKSUM = IntField.length10(27);
    private static final int CHECKSUM_MASK = 0x3FF;
    private static final int CHECKSUM_INITIAL_FILL = 0x393;
    private static final int CHECKSUM_INITIAL_OPERAND = 0x36E;
    private static final int CHECKSUM_POLYNOMIAL = 0x225;

    /**
     * The 27 data bits are sent XORed with this value: 0xCC38 on the address, the group flag inverted and 0x0D5 on the
     * command.  The checksum is calculated from the masked bits.
     */
    private static final int DATA_MASK = (0xCC38 << 11) | 0x400 | 0x0D5;

    /**
     * Marks the place of a word that was not received, so that a message is not assembled across the gap.
     */
    public static final OutboundSignallingWord MISSED = new OutboundSignallingWord();

    private final CorrectedBinaryMessage mMessage;
    private final boolean mValid;

    /**
     * Constructs an instance
     * @param frame of 76 bits that followed the sync pattern
     */
    public OutboundSignallingWord(CorrectedBinaryMessage frame)
    {
        mMessage = decode(frame);
        mValid = getChecksum(mMessage) == (~mMessage.getInt(CHECKSUM) & CHECKSUM_MASK);

        for(int x = 0; x < DATA_LENGTH; x++)
        {
            if(((DATA_MASK >> (DATA_LENGTH - 1 - x)) & 1) == 1)
            {
                mMessage.flip(x);
            }
        }
    }

    /**
     * Constructs the missed word marker
     */
    private OutboundSignallingWord()
    {
        mMessage = new CorrectedBinaryMessage(INFORMATION_LENGTH);
        mValid = false;
    }

    /**
     * Decodes a word from soft symbols with a Viterbi decoder.
     *
     * The parity bits are a rate 1/2 convolutional code with a memory of one bit: each parity bit is the XOR of its
     * information bit and the information bit before it.  The decoder finds the information bits with the encoding
     * that is closest to the soft symbols, which uses the strength of each symbol, where the hard decision decoder of
     * the frame constructor only corrects isolated bit errors.
     *
     * The corrected bit count of the word's message is the number of frame bits whose hard decision differs from the
     * encoding of the decoded information bits.
     * @param soft symbols of the 76-bit interleaved frame: positive for a one bit, with the magnitude as the strength
     * @return word, which is valid if the decoded bits pass the checksum
     */
    public static OutboundSignallingWord decode(float[] soft)
    {
        //Metric of the best path that ends in each state: the state is the value of the previous information bit
        float metric0 = 0;
        float metric1 = Float.NEGATIVE_INFINITY;
        boolean[][] fromOne = new boolean[INFORMATION_LENGTH][2];

        for(int x = 0; x < INFORMATION_LENGTH; x++)
        {
            float information = soft[getFrameIndex(2 * x)];
            float parity = soft[getFrameIndex(2 * x + 1)];

            //Information bit 0: the parity bit equals the previous information bit
            float zeroFromZero = metric0 - information - parity;
            float zeroFromOne = metric1 - information + parity;

            //Information bit 1: the parity bit is the inverse of the previous information bit
            float oneFromZero = metric0 + information + parity;
            float oneFromOne = metric1 + information - parity;

            fromOne[x][0] = zeroFromOne > zeroFromZero;
            fromOne[x][1] = oneFromOne > oneFromZero;
            metric0 = Math.max(zeroFromZero, zeroFromOne);
            metric1 = Math.max(oneFromZero, oneFromOne);
        }

        boolean[] information = new boolean[INFORMATION_LENGTH];
        boolean state = metric1 > metric0;

        for(int x = INFORMATION_LENGTH - 1; x >= 0; x--)
        {
            information[x] = state;
            state = fromOne[x][state ? 1 : 0];
        }

        //Encode the decoded bits into a frame and count the bits that differ from the hard decisions
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FRAME_LENGTH);
        boolean previous = false;
        int corrected = 0;

        for(int x = 0; x < INFORMATION_LENGTH; x++)
        {
            int informationIndex = getFrameIndex(2 * x);
            int parityIndex = getFrameIndex(2 * x + 1);
            boolean parity = information[x] ^ previous;
            previous = information[x];

            if(information[x])
            {
                frame.set(informationIndex);
            }

            if(parity)
            {
                frame.set(parityIndex);
            }

            if(information[x] != (soft[informationIndex] >= 0))
            {
                corrected++;
            }

            if(parity != (soft[parityIndex] >= 0))
            {
                corrected++;
            }
        }

        OutboundSignallingWord word = new OutboundSignallingWord(frame);
        word.getMessage().setCorrectedBitCount(corrected);
        return word;
    }

    /**
     * Removes the interleaving from the frame and corrects the information bits.
     *
     * Each parity bit is the XOR of its information bit and the information bit before it, so one wrong information
     * bit fails the parity of that bit and of the next bit.  An information bit is corrected when both fail.  The
     * corrected bit count of the returned message is the number of bits corrected.
     * @param frame of 76 interleaved bits
     * @return the 38 information bits
     */
    private static CorrectedBinaryMessage decode(CorrectedBinaryMessage frame)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(INFORMATION_LENGTH);
        boolean[] parityFailed = new boolean[INFORMATION_LENGTH];
        boolean previous = false;

        for(int x = 0; x < INFORMATION_LENGTH; x++)
        {
            boolean information = frame.get(getFrameIndex(2 * x));
            boolean parity = frame.get(getFrameIndex(2 * x + 1));

            if(information)
            {
                message.set(x);
            }

            parityFailed[x] = information ^ previous ^ parity;
            previous = information;
        }

        int corrected = 0;

        for(int x = 0; x < INFORMATION_LENGTH - 1; x++)
        {
            if(parityFailed[x] && parityFailed[x + 1])
            {
                message.flip(x);
                corrected++;
            }
        }

        message.setCorrectedBitCount(corrected);
        return message;
    }

    /**
     * Index in the interleaved frame of a bit.  The frame is sent as 4 rows of 19 bits, read by column.
     * @param index of the bit before interleaving
     * @return index of the bit in the frame
     */
    private static int getFrameIndex(int index)
    {
        return (index % INTERLEAVE_COLUMNS) * INTERLEAVE_ROWS + (index / INTERLEAVE_COLUMNS);
    }

    /**
     * Calculates the checksum of the 27 data bits.
     * @param message with the masked data bits
     * @return checksum
     */
    private static int getChecksum(CorrectedBinaryMessage message)
    {
        int checksum = CHECKSUM_INITIAL_FILL;
        int operand = CHECKSUM_INITIAL_OPERAND;

        for(int x = 0; x < DATA_LENGTH; x++)
        {
            operand = (operand & 1) == 1 ? (operand >> 1) ^ CHECKSUM_POLYNOMIAL : operand >> 1;

            if(message.get(x))
            {
                checksum ^= operand;
            }
        }

        return checksum;
    }

    /**
     * Indicates if this word passed the checksum.  The missed word marker is not valid.
     */
    public boolean isValid()
    {
        return mValid;
    }

    /**
     * Underlying binary message: the 38 corrected information bits with the mask removed from the data bits.
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * Address field: a radio ID, a talkgroup with status bits, a system ID or data, according to the message.
     */
    public int getAddress()
    {
        return mMessage.getInt(ADDRESS);
    }

    /**
     * Indicates if the group flag is set.  For most messages this indicates that the address is a talkgroup.
     */
    public boolean isGroup()
    {
        return mMessage.get(GROUP_FLAG);
    }

    /**
     * Command field: a command, or the channel number of a channel that the address is assigned to.
     */
    public int getCommand()
    {
        return mMessage.getInt(COMMAND);
    }

    @Override
    public String toString()
    {
        return String.format("%04X %s %03X", getAddress(), isGroup() ? "G" : "I", getCommand());
    }
}
