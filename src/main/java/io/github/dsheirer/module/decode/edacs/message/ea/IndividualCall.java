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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import java.util.ArrayList;
import java.util.List;

/**
 * Individual (unit to unit) voice call assignment or update.  A system test call is sent as an individual call with a
 * target and source of zero.
 */
public class IndividualCall extends VoiceChannelGrant
{
    private static final int DIGITAL_FLAG = 6;
    private static final int UPDATE_FLAG = 7;
    private static final IntField TARGET = IntField.range(8, 27);
    private EDACSRadio mTarget;
    private EDACSRadio mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public IndividualCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.INDIVIDUAL_CALL;
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(WORD_2_LCN);
    }

    @Override
    public boolean isDigital()
    {
        return getMessage().get(DIGITAL_FLAG);
    }

    @Override
    public boolean isUpdate()
    {
        return getMessage().get(UPDATE_FLAG);
    }

    @Override
    public DecodeEventType getCallEventType()
    {
        return DecodeEventType.CALL_UNIT_TO_UNIT;
    }

    /**
     * Called radio
     */
    public EDACSRadio getTarget()
    {
        if(mTarget == null)
        {
            mTarget = new EDACSRadio(getMessage().getInt(TARGET), Role.TO);
        }

        return mTarget;
    }

    /**
     * Calling radio
     */
    public EDACSRadio getSource()
    {
        if(mSource == null)
        {
            mSource = new EDACSRadio(getMessage().getInt(SOURCE), Role.FROM);
        }

        return mSource;
    }

    /**
     * Indicates if this is a system test call, which has no target and no source.
     */
    public boolean isTestCall()
    {
        return getTarget().getValue() == 0 && getSource().getValue() == 0;
    }

    /**
     * Indicates if this message assigns the call to a working channel that can be followed.  A test call is not
     * followed.
     */
    @Override
    public boolean hasVoiceChannel()
    {
        return super.hasVoiceChannel() && !isTestCall();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();

            if(getTarget().getValue() > 0)
            {
                mIdentifiers.add(getTarget());
            }

            if(getSource().getValue() > 0)
            {
                mIdentifiers.add(getSource());
            }
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(isTestCall())
        {
            sb.append(" TEST CALL");
        }
        else
        {
            sb.append(isDigital() ? " DIGITAL" : " ANALOG");
            sb.append(isUpdate() ? " UPDATE" : " ASSIGNMENT");
            sb.append(" FM:").append(getSource());
            sb.append(" TO:").append(getTarget());
        }

        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
