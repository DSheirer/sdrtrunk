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
 * System all call voice assignment or update (TSB 69.3 6.2.4.19).  The call is to every radio on the system, which is
 * reported as the all call talkgroup.
 */
public class StandardAllCall extends EDACSStandardMessage implements IVoiceChannelGrant
{
    private static final int DIGITAL_FLAG = 16;
    private static final int UPDATE_FLAG = 17;
    private static final FragmentedIntField SOURCE = FragmentedIntField.of(WORD_2 + 20, WORD_2 + 21, WORD_2 + 22,
        WORD_2 + 23, WORD_2 + 24, WORD_2 + 25, WORD_2 + 26, 21, 22, 23, 24, 25, 26, 27);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardAllCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.ALL_CALL;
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
        return getMessage().get(UPDATE_FLAG);
    }

    @Override
    public boolean hasVoiceChannel()
    {
        return isChannel(getLcn());
    }

    /**
     * All call talkgroup
     */
    public EDACSStandardTalkgroup getGroup()
    {
        return new EDACSStandardTalkgroup(EDACSStandardTalkgroup.ALLCALL_TALKGROUP);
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
        sb.append(isDigital() ? " DIGITAL" : " ANALOG");
        sb.append(isUpdate() ? " UPDATE" : " ASSIGNMENT");
        sb.append(" FM:").append(getSource());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
