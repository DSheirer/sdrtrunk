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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Group voice call assignment, normal or emergency (TSB 69.3 6.2.4.1 and 6.2.4.2).
 */
public class StandardGroupCall extends EDACSStandardMessage implements IVoiceChannelGrant
{
    private static final int DIGITAL_FLAG = 1;
    private static final int EMERGENCY_FLAG = 2;
    private static final int TRANSMISSION_TRUNKED_FLAG = 16;
    private static final FragmentedIntField SOURCE = FragmentedIntField.of(3, 4, 5, 6, 7, 8, 9, WORD_2 + 4, WORD_2 + 5,
        WORD_2 + 6, WORD_2 + 7, WORD_2 + 8, WORD_2 + 9, WORD_2 + 10);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardGroupCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return isDigital() ? EDACSMessageType.DIGITAL_GROUP_CALL : EDACSMessageType.ANALOG_GROUP_CALL;
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(LCN_D);
    }

    @Override
    public boolean isDigital()
    {
        return getMessage().get(DIGITAL_FLAG);
    }

    @Override
    public boolean isUpdate()
    {
        return false;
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

    /**
     * Calling radio
     */
    public EDACSRadio getSource()
    {
        return new EDACSRadio(getMessage().getInt(SOURCE), Role.FROM);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getGroup(), getSource());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" ASSIGNMENT FM:").append(getSource());
        sb.append(" TO:");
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
