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

package io.github.dsheirer.module.decode.edacs.message.standard;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Base EDACS Standard and Networked control channel message.
 *
 * The message type is 3 bits (MT-A).  An MT-A value of 7 is followed by 3 more bits (MT-B), and an MT-B value of 7 by
 * 5 more (MT-D).  The first word is the message.  The second carries what does not fit in the first, for the messages
 * that need it.
 *
 * The field layouts are from DSD-FME edacs-fme.c, which follows TIA/EIA TSB 69.3 with some additions that were found
 * on live systems.
 */
public abstract class EDACSStandardMessage extends EDACSControlMessage
{
    private static final IntField MESSAGE_TYPE_A = IntField.length3(0);
    private static final IntField MESSAGE_TYPE_B = IntField.length3(3);
    private static final IntField MESSAGE_TYPE_D = IntField.length5(6);
    private static final int MESSAGE_TYPE_A_ESK_MASK = 0x5;

    /** LCN of a message that is identified by MT-A or MT-B */
    protected static final IntField LCN = IntField.length5(8);

    /** LCN of a group call assignment, and of a message that is identified by MT-D */
    protected static final IntField LCN_D = IntField.length5(11);
    protected static final IntField GROUP = IntField.length11(17);
    protected static final IntField LOGICAL_ID = IntField.length14(14);
    protected static final IntField WORD_2_GROUP = IntField.length11(WORD_2 + 17);
    protected static final IntField WORD_2_LOGICAL_ID = IntField.length14(WORD_2 + 14);

    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected EDACSStandardMessage(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    /**
     * Message type A of a frame.
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public static int getMessageTypeA(CorrectedBinaryMessage frame, boolean esk)
    {
        return vote(frame, MESSAGE_TYPE_A) ^ (esk ? MESSAGE_TYPE_A_ESK_MASK : 0);
    }

    /**
     * Message type B of a frame, which is only a message type when message type A is 7
     */
    public static int getMessageTypeB(CorrectedBinaryMessage frame)
    {
        return vote(frame, MESSAGE_TYPE_B);
    }

    /**
     * Message type D of a frame, which is only a message type when message types A and B are 7
     */
    public static int getMessageTypeD(CorrectedBinaryMessage frame)
    {
        return vote(frame, MESSAGE_TYPE_D);
    }

    /**
     * Message type A field value of this message, with the ESK mask removed
     */
    public int getMessageTypeA()
    {
        return getMessage().getInt(MESSAGE_TYPE_A);
    }

    /**
     * Message type B field value of this message, which is only a message type when message type A is 7
     */
    public int getMessageTypeB()
    {
        return getMessage().getInt(MESSAGE_TYPE_B);
    }

    /**
     * Message type D field value of this message, which is only a message type when message types A and B are 7
     */
    public int getMessageTypeD()
    {
        return getMessage().getInt(MESSAGE_TYPE_D);
    }

    /**
     * Creates the identifiers of the message.  A radio with the value 0 is not a radio and is left out.
     */
    protected List<Identifier> createIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();

            for(Identifier identifier : createIdentifiers())
            {
                if(!(identifier instanceof EDACSRadio radio) || radio.getValue() > 0)
                {
                    mIdentifiers.add(identifier);
                }
            }
        }

        return mIdentifiers;
    }

    /**
     * Creates a talkgroup from a field.
     */
    protected EDACSStandardTalkgroup talkgroup(IntField field)
    {
        return new EDACSStandardTalkgroup(getMessage().getInt(field));
    }

    /**
     * Creates a radio from a field.
     */
    protected EDACSRadio radio(IntField field, Role role)
    {
        return new EDACSRadio(getMessage().getInt(field), role);
    }

    /**
     * Appends a talkgroup with its agency-fleet-subfleet (AFS) format.
     */
    protected static void appendGroup(StringBuilder sb, EDACSStandardTalkgroup group)
    {
        sb.append(group).append(" (").append(group.getAfs()).append(")");
    }
}
