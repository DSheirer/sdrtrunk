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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import java.util.ArrayList;
import java.util.List;

/**
 * Base group voice call assignment or update.
 */
public abstract class GroupVoiceCall extends VoiceChannelGrant
{
    private static final int UPDATE_FLAG = 11;
    private static final int TRANSMISSION_TRUNKED_FLAG = WORD_2 + 6;
    private static final int EMERGENCY_FLAG = WORD_2 + 7;
    private EDACSTalkgroup mGroup;
    private EDACSRadio mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected GroupVoiceCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    @Override
    public boolean isUpdate()
    {
        return getMessage().get(UPDATE_FLAG);
    }

    /**
     * Indicates if the channel is assigned for one transmission (transmission trunking) or for the conversation
     * (message trunking).
     */
    public boolean isTransmissionTrunked()
    {
        return getMessage().get(TRANSMISSION_TRUNKED_FLAG);
    }

    /**
     * Indicates if this is an emergency call.
     */
    public boolean isEmergency()
    {
        return getMessage().get(EMERGENCY_FLAG);
    }

    /**
     * Called talkgroup
     */
    public EDACSTalkgroup getGroup()
    {
        if(mGroup == null)
        {
            mGroup = new EDACSTalkgroup(getMessage().getInt(GROUP));
        }

        return mGroup;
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
     * Indicates if this message assigns the call to a working channel that can be followed.  Talkgroup 0 is not a
     * group call.
     */
    @Override
    public boolean hasVoiceChannel()
    {
        return super.hasVoiceChannel() && getGroup().getValue() != 0;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getGroup());

            if(getSource().getValue() > 0)
            {
                mIdentifiers.add(getSource());
            }
        }

        return mIdentifiers;
    }

    /**
     * Creates a string builder with the message type and the fields of the call.
     */
    protected StringBuilder getCallBuilder()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(isUpdate() ? " UPDATE" : " ASSIGNMENT");
        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getGroup());
        appendLcn(sb, getLcn());

        if(isTransmissionTrunked())
        {
            sb.append(" TRANSMISSION TRUNKED");
        }

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        return sb;
    }
}
