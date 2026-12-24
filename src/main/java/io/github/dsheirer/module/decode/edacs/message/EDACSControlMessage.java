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

package io.github.dsheirer.module.decode.edacs.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.message.ea.BCH_40_28_EDACS;

/**
 * Base EDACS control channel message, for Standard, Networked and Extended Addressing (EA) control channels.
 *
 * A control channel frame carries two 40-bit words, each sent three times with the second copy inverted.  Each word is
 * 28 message bits followed by 12 BCH parity bits.  This class majority votes the three copies of each word, checks
 * the parity of each voted word and removes the EDACS Security Key (ESK) mask.  The binary message that this class
 * holds is the two voted words: word 1 in bits 0-39 and word 2 in bits 40-79.
 */
public abstract class EDACSControlMessage extends EDACSMessage
{
    /**
     * Length in bits of the frame that follows the sync pattern: 3 copies of each of the 2 words.
     */
    public static final int FRAME_LENGTH = 240;
    private static final int WORD_LENGTH = BCH_40_28_EDACS.CODEWORD_LENGTH;
    private static final int COPIES = 3;
    private static final int MESSAGE_LENGTH = 2 * WORD_LENGTH;

    /**
     * Index of the first bit of word 2 in the message
     */
    protected static final int WORD_2 = WORD_LENGTH;

    /**
     * Highest logical channel number (LCN) that is a channel.  Values above this are call status values.
     */
    public static final int MAXIMUM_LCN = 25;

    /**
     * An EDACS Security Key (ESK) system XORs the first 8 bits of each word with 0xA0, which changes the first and
     * third bits.  The parity bits are calculated from the masked word.
     */
    private static final int[] ESK_MASK_INDICES = {0, 2, WORD_2, WORD_2 + 2};

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected EDACSControlMessage(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(vote(frame), timestamp);
        setValid(BCH_40_28_EDACS.passes(getMessage(), 0) && BCH_40_28_EDACS.passes(getMessage(), WORD_2));

        if(esk)
        {
            for(int index : ESK_MASK_INDICES)
            {
                getMessage().flip(index);
            }
        }
    }

    /**
     * Majority votes the bits of one field of the message.
     * @param frame of 240 bits
     * @param field of the message
     * @return voted value of the field
     */
    protected static int vote(CorrectedBinaryMessage frame, IntField field)
    {
        int value = 0;

        for(int index = field.start(); index <= field.end(); index++)
        {
            value = (value << 1) | (count(frame, index) >= 2 ? 1 : 0);
        }

        return value;
    }

    /**
     * Majority votes the three copies of each word in the frame.  The corrected bit count of the returned message is
     * the number of copy bits that the vote overruled.
     * @param frame of 240 bits
     * @return message with the 2 voted words
     */
    private static CorrectedBinaryMessage vote(CorrectedBinaryMessage frame)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(MESSAGE_LENGTH);
        int overruled = 0;

        for(int index = 0; index < MESSAGE_LENGTH; index++)
        {
            int count = count(frame, index);

            if(count >= 2)
            {
                message.set(index);
            }

            if(count == 1 || count == 2)
            {
                overruled++;
            }
        }

        message.setCorrectedBitCount(overruled);
        return message;
    }

    /**
     * Counts the copies of a message bit that are set.  The second copy is sent inverted.
     * @param frame of 240 bits
     * @param index of the message bit, 0-79
     * @return count of 0 to 3
     */
    private static int count(CorrectedBinaryMessage frame, int index)
    {
        int copy1 = (index / WORD_LENGTH) * WORD_LENGTH * COPIES + (index % WORD_LENGTH);
        int count = frame.get(copy1) ? 1 : 0;
        count += frame.get(copy1 + WORD_LENGTH) ? 0 : 1;
        count += frame.get(copy1 + 2 * WORD_LENGTH) ? 1 : 0;
        return count;
    }

    /**
     * Indicates if the logical channel number (LCN) is a channel and not a call status value.
     * @param lcn to test
     * @return true if the LCN is 1-25
     */
    public static boolean isChannel(int lcn)
    {
        return 0 < lcn && lcn <= MAXIMUM_LCN;
    }

    /**
     * Creates a string builder that starts with the message type.
     */
    protected StringBuilder getMessageBuilder()
    {
        return new StringBuilder(getMessageType().toString().toUpperCase());
    }

    /**
     * Appends the logical channel number (LCN) to the builder, with the call status for an LCN value that is not a
     * channel.
     * @param sb to append to
     * @param lcn value
     */
    protected static void appendLcn(StringBuilder sb, int lcn)
    {
        sb.append(" LCN:").append(lcn);

        switch(lcn)
        {
            case 26:
            case 27:
                sb.append(" RESERVED STATUS");
                break;
            case 28:
                sb.append(" CONVERT TO CALLEE");
                break;
            case 29:
                sb.append(" CALL QUEUED");
                break;
            case 30:
                sb.append(" SYSTEM BUSY");
                break;
            case 31:
                sb.append(" CALL DENIED");
                break;
            default:
                break;
        }
    }
}
