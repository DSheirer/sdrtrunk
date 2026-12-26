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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import java.util.List;

/**
 * Individual (unit to unit) voice call assignment (TSB 69.3 6.2.4.9) or channel update (6.2.4.7).  The two have the
 * same fields, except for the position of the digital flag.  A system test call is sent as an individual call with a
 * target and source of zero.
 */
public class StandardIndividualCall extends EDACSStandardMessage implements IVoiceChannelGrant
{
    private static final int UPDATE_DIGITAL_FLAG = 7;
    private static final int ASSIGNMENT_DIGITAL_FLAG = 13;
    private final boolean mUpdate;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     * @param update true for a channel update, false for an assignment
     */
    public StandardIndividualCall(CorrectedBinaryMessage frame, boolean esk, long timestamp, boolean update)
    {
        super(frame, esk, timestamp);
        mUpdate = update;
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.INDIVIDUAL_CALL;
    }

    @Override
    public DecodeEventType getCallEventType()
    {
        return DecodeEventType.CALL_UNIT_TO_UNIT;
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    @Override
    public boolean isDigital()
    {
        return getMessage().get(mUpdate ? UPDATE_DIGITAL_FLAG : ASSIGNMENT_DIGITAL_FLAG);
    }

    @Override
    public boolean isUpdate()
    {
        return mUpdate;
    }

    /**
     * Called radio
     */
    public EDACSRadio getTarget()
    {
        return radio(LOGICAL_ID, Role.TO);
    }

    /**
     * Calling radio
     */
    public EDACSRadio getSource()
    {
        return radio(WORD_2_LOGICAL_ID, Role.FROM);
    }

    /**
     * Indicates if this is a system test call, which has no target and no source.
     */
    public boolean isTestCall()
    {
        return getTarget().getValue() == 0 && getSource().getValue() == 0;
    }

    @Override
    public boolean hasVoiceChannel()
    {
        return isChannel(getLcn()) && !isTestCall();
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getTarget(), getSource());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(isDigital() ? " DIGITAL" : " ANALOG");
        sb.append(isUpdate() ? " UPDATE" : " ASSIGNMENT");
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getTarget());
        appendLcn(sb, getLcn());

        if(isTestCall())
        {
            sb.append(" TEST CALL");
        }

        return sb.toString();
    }
}
