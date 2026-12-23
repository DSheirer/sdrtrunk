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
import io.github.dsheirer.module.decode.edacs.message.IDataChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Data call channel assignment (TSB 69.3 6.2.4.3).  The decoder reports it as an event and does not
 * follow it.
 */
public class StandardDataCall extends EDACSStandardMessage implements IDataChannelGrant
{
    private static final int INDIVIDUAL_CALL_FLAG = 3;
    private static final int FROM_RADIO_FLAG = 4;
    private static final int INDIVIDUAL_ID_FLAG = 13;
    private static final FragmentedIntField PORT = FragmentedIntField.of(5, 6, 7, WORD_2 + 5, WORD_2 + 6, WORD_2 + 7);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardDataCall(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DATA_CALL;
    }

    @Override
    public int getLcn()
    {
        return getMessage().getInt(LCN);
    }

    /**
     * Data port
     */
    public int getPort()
    {
        return getMessage().getInt(PORT);
    }

    /**
     * Indicates if the call is to one radio, or to a group.
     */
    public boolean isIndividualCall()
    {
        return getMessage().get(INDIVIDUAL_CALL_FLAG);
    }

    /**
     * Indicates if the data is from the radio, or to it.
     */
    public boolean isFromRadio()
    {
        return getMessage().get(FROM_RADIO_FLAG);
    }

    /**
     * Talkgroup or radio of the call
     */
    public Identifier getParty()
    {
        return getMessage().get(INDIVIDUAL_ID_FLAG) ? radio(LOGICAL_ID, isFromRadio() ? Role.FROM : Role.TO) :
            talkgroup(GROUP);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getParty());
    }

    @Override
    public String getDataCallDetails()
    {
        return (isIndividualCall() ? "INDIVIDUAL" : "GROUP") + (isFromRadio() ? " FROM RADIO" : " TO RADIO") +
            " PORT " + getPort();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(isIndividualCall() ? " INDIVIDUAL" : " GROUP");
        sb.append(isFromRadio() ? " FM:" : " TO:").append(getParty());
        sb.append(" PORT:").append(getPort());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
