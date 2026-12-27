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

package io.github.dsheirer.module.decode.fsk4;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;

/** Reports observed bursts. There is no verified payload from which to derive map coordinates. */
public class Fsk4BurstDecoderState extends DecoderState
{
    private int mBursts;

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof Fsk4BurstMessage burst && burst.isValid())
        {
            mBursts++;
            broadcast(DecodeEvent.builder(DecodeEventType.DATA_PACKET, burst.getTimestamp())
                .channel(getCurrentChannel()).protocol(burst.getProtocol())
                .identifiers(getIdentifierCollection().copyOf()).details(burst.toString()).build());
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.FSK4_9600;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == DecoderStateEvent.Event.REQUEST_RESET)
        {
            resetState();
        }
    }

    @Override
    public String getActivitySummary()
    {
        return "9600 baud 4FSK bursts " + mBursts;
    }
}
