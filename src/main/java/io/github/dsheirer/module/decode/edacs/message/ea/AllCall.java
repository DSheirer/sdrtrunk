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
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * System all call voice assignment or update.  The call is to every radio on the system, which is reported as the all
 * call talkgroup.
 */
public class AllCall extends VoiceChannelGrant
{
    private static final int DIGITAL_FLAG = 11;
    private static final int UPDATE_FLAG = 12;
    private EDACSTalkgroup mGroup;
    private EDACSRadio mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public AllCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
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
        return getMessage().get(UPDATE_FLAG);
    }

    /**
     * All call talkgroup
     */
    public EDACSTalkgroup getGroup()
    {
        if(mGroup == null)
        {
            mGroup = new EDACSTalkgroup(EDACSTalkgroup.ALLCALL_TALKGROUP);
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
