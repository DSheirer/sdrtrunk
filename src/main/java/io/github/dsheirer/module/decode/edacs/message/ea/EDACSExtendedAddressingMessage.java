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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Base EDACS Extended Addressing (EA) control channel message.
 *
 * The field layouts of the Extended Addressing messages are from DSD-FME edacs-fme.c and US patent 7,546,135 B2.
 */
public abstract class EDACSExtendedAddressingMessage extends EDACSControlMessage
{
    private static final IntField MESSAGE_TYPE_1 = IntField.length5(0);
    private static final IntField MESSAGE_TYPE_2 = IntField.length4(5);
    protected static final IntField LCN = IntField.length5(6);
    protected static final IntField GROUP = IntField.length16(12);
    protected static final IntField WORD_2_LCN = IntField.length5(WORD_2 + 3);
    protected static final IntField SOURCE = IntField.range(WORD_2 + 8, WORD_2 + 27);

    /**
     * EDACS Security Key (ESK) mask of the message type 1 field: the first and third bits.
     */
    private static final int MESSAGE_TYPE_1_ESK_MASK = 0x14;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected EDACSExtendedAddressingMessage(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    /**
     * Identifies the message type of a frame.
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @return message type
     */
    public static EDACSMessageType getMessageType(CorrectedBinaryMessage frame, boolean esk)
    {
        int mt1 = vote(frame, MESSAGE_TYPE_1);

        if(esk)
        {
            mt1 ^= MESSAGE_TYPE_1_ESK_MASK;
        }

        return EDACSMessageType.fromValue(mt1, vote(frame, MESSAGE_TYPE_2));
    }

    /**
     * Message type 1 field value
     */
    public int getMessageType1()
    {
        return getMessage().getInt(MESSAGE_TYPE_1);
    }

    /**
     * Message type 2 field value, which is only a message type when message type 1 is 0x1F
     */
    public int getMessageType2()
    {
        return getMessage().getInt(MESSAGE_TYPE_2);
    }
}
