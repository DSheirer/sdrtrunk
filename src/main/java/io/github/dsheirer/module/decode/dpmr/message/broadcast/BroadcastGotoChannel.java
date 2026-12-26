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

package io.github.dsheirer.module.decode.dpmr.message.broadcast;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRTalkgroupIdentifier;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.List;

/**
 * Broadcast goto channel (MT = 11 with MI_TYPE = 3, clause 5.2.13.4): directs the called MS or talkgroup to a traffic
 * channel for the call.  The calling party address follows in the SYScast2 and SYScast3 fields.
 */
public class BroadcastGotoChannel extends BroadcastMessage
{
    private static final IntField CALLED_ADDRESS = IntField.length24(4);
    private static final IntField TRANSMIT_CHANNEL = IntField.length15(28);
    private static final FragmentedIntField RECEIVE_CHANNEL = FragmentedIntField.of(43, 44, 45, 46, 47, 48, 49, 50, 51,
        55, 56, 57, 58, 59, 60);
    private static final IntField COMMUNICATION_MODE = IntField.length3(52);
    private static final int SEPARATION = 64;
    private static final IntField BAND = IntField.length4(65);
    private static final int EMERGENCY = 69;
    private static final int BROADCAST = 70;
    private DPMRTalkgroupIdentifier mCalledParty;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public BroadcastGotoChannel(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.BROADCAST_GOTO_CHANNEL;
    }

    /**
     * Called party: MS, talkgroup or gateway
     */
    public DPMRTalkgroupIdentifier getCalledParty()
    {
        if(mCalledParty == null)
        {
            mCalledParty = DPMRTalkgroupIdentifier.createTo(getMessage().getInt(CALLED_ADDRESS));
        }

        return mCalledParty;
    }

    /**
     * Communications mode of the call
     */
    public CommunicationMode getCommunicationMode()
    {
        return CommunicationMode.fromValue(getMessage().getInt(COMMUNICATION_MODE));
    }

    /**
     * MS transmit frequency in Hertz
     */
    public long getTransmitFrequency()
    {
        return DPMRFrequency.getFrequency(getMessage().getInt(BAND), getMessage().get(SEPARATION),
            getMessage().getInt(TRANSMIT_CHANNEL));
    }

    /**
     * MS receive frequency in Hertz
     */
    public long getReceiveFrequency()
    {
        return DPMRFrequency.getFrequency(getMessage().getInt(BAND), getMessage().get(SEPARATION),
            getMessage().getInt(RECEIVE_CHANNEL));
    }

    /**
     * Indicates an emergency call
     */
    public boolean isEmergency()
    {
        return getMessage().get(EMERGENCY);
    }

    /**
     * Indicates a broadcast call
     */
    public boolean isBroadcast()
    {
        return getMessage().get(BROADCAST);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of(getCalledParty());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" TO:").append(DPMRAddress.format(getCalledParty().getValue()))
            .append(" MODE:").append(getCommunicationMode()).append(" RX:").append(getReceiveFrequency())
            .append(" TX:").append(getTransmitFrequency());

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        if(isBroadcast())
        {
            sb.append(" BROADCAST");
        }

        return sb.toString();
    }
}
