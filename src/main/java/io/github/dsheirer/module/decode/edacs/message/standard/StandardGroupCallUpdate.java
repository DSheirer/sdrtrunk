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
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Channel update for a group voice call in progress (TSB 69.3 6.2.4.7).  The update does not name the calling radio.
 */
public class StandardGroupCallUpdate extends EDACSStandardMessage implements IVoiceChannelGrant
{
    private static final int TRANSMISSION_TRUNKED_FLAG = 6;
    private static final int DIGITAL_FLAG = 7;
    private static final IntField INDIVIDUAL_FLAG = IntField.range(13, 13);
    private static final int EMERGENCY_FLAG = 14;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardGroupCallUpdate(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    /**
     * Indicates if a channel update is for a group call, or for an individual call.
     * @param frame of 240 bits of a channel update
     */
    public static boolean isGroupUpdate(CorrectedBinaryMessage frame)
    {
        return vote(frame, INDIVIDUAL_FLAG) == 0;
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return isDigital() ? EDACSMessageType.DIGITAL_GROUP_CALL : EDACSMessageType.ANALOG_GROUP_CALL;
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    @Override
    public boolean isDigital()
    {
        return getMessage().get(DIGITAL_FLAG);
    }

    @Override
    public boolean isUpdate()
    {
        return true;
    }

    @Override
    public boolean hasVoiceChannel()
    {
        return isChannel(getLcn());
    }

    /**
     * Indicates if this is an emergency call.
     */
    public boolean isEmergency()
    {
        return getMessage().get(EMERGENCY_FLAG);
    }

    /**
     * Indicates if the channel is assigned for one transmission, or for the conversation (message trunking).
     */
    public boolean isTransmissionTrunked()
    {
        return getMessage().get(TRANSMISSION_TRUNKED_FLAG);
    }

    /**
     * Called talkgroup
     */
    public EDACSStandardTalkgroup getGroup()
    {
        return talkgroup(GROUP);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getGroup());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" UPDATE TO:");
        appendGroup(sb, getGroup());
        appendLcn(sb, getLcn());

        if(!isTransmissionTrunked())
        {
            sb.append(" MESSAGE TRUNKED");
        }

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        return sb.toString();
    }
}
