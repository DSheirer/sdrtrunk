/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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

package io.github.dsheirer.module.decode.p25.phase1.message.tsbk.harris.osp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBandReceiver;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.OSPMessage;
import java.util.List;

/**
 * Harris outbound opcode 1. Constant broadcast that lists the site's HVD channels, with unused entries set to FFFF. The
 * first channel is the observed HVD carrier at AEP Amsterdam (8-1422, 859.8875 MHz) and AEP Steubenville (8-846,
 * 856.2875 MHz). The other channels were never observed in use and the remaining fields are unconfirmed.
 *
 * The announcement alone doesn't show that HVD is on the air. The Phase 2 form (MAC opcode 0x81) is also broadcast with
 * no channels, and by an AEP site where the first two channels are backup control channels.
 */
public class L3HarrisHVDChannelAnnouncement extends OSPMessage implements IFrequencyBandReceiver
{
    private static final IntField HVD_CHANNEL_BAND = IntField.length4(32);
    private static final IntField HVD_CHANNEL_NUMBER = IntField.length12(36);

    private APCO25Channel mChannel;

    public L3HarrisHVDChannelAnnouncement(P25P1DataUnitID dataUnitId, CorrectedBinaryMessage message, int nac,
                                          long timestamp)
    {
        super(dataUnitId, message, nac, timestamp);
    }

    public APCO25Channel getChannel()
    {
        if(mChannel == null)
        {
            mChannel = APCO25Channel.create(getMessage().getInt(HVD_CHANNEL_BAND), getMessage().getInt(HVD_CHANNEL_NUMBER));
        }

        return mChannel;
    }

    public boolean hasChannel()
    {
        int word = getMessage().getInt(32, 47);
        return word != 0 && word != 0xFFFF;
    }

    @Override
    public List<IBandChannelDescriptor> getChannels()
    {
        return hasChannel() ? List.of(getChannel()) : List.of();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }

    @Override
    public String toString()
    {
        return getMessageStub() + (hasChannel() ? " CHAN:" + getChannel() : " NO CHANNEL") +
            " MSG:" + getMessage().toHexString();
    }
}
