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
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import java.util.List;

/**
 * Interconnect (telephone) voice call assignment (TSB 69.3 6.2.4.6).  The other party is a telephone, so the talkgroup
 * or radio is reported as the called party whichever side placed the call.
 */
public class StandardInterconnectCall extends EDACSStandardMessage implements IVoiceChannelGrant
{
    private static final int DIGITAL_FLAG = 6;
    private static final int INDIVIDUAL_ID_FLAG = 13;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardInterconnectCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.INTERCONNECT_CALL;
    }

    @Override
    public DecodeEventType getCallEventType()
    {
        return DecodeEventType.CALL_INTERCONNECT;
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
        return false;
    }

    @Override
    public boolean hasVoiceChannel()
    {
        return isChannel(getLcn());
    }

    /**
     * Talkgroup or radio on the system side of the call
     */
    public Identifier getTarget()
    {
        return getMessage().get(INDIVIDUAL_ID_FLAG) ? radio(LOGICAL_ID, Role.TO) : talkgroup(GROUP);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getTarget());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(isDigital() ? " DIGITAL" : " ANALOG");
        sb.append(" TO:").append(getTarget());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
