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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dgps.message.DgpsMessage;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.protocol.Protocol;

/** Broadcasts the data channel state and one event per verified transmission. */
public class DgpsDecoderState extends DecoderState
{
    private int mFrames;
    private int mPositions;

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof DgpsMessage dgps && dgps.isValid())
        {
            broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.DECODE, State.DATA));
            mFrames++;
            getIdentifierCollection().update(dgps.getIdentifiers());
            GeoPosition location = dgps.getLocation();
            if(location != null)
            {
                mPositions++;
                broadcast(PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, dgps.getTimestamp())
                    .channel(getCurrentChannel()).protocol(Protocol.DGPS).location(location)
                    .identifiers(getIdentifierCollection().copyOf()).details(dgps.toString()).build());
            }
            else
            {
                broadcast(DecodeEvent.builder(DecodeEventType.DATA_PACKET, dgps.getTimestamp())
                    .channel(getCurrentChannel()).protocol(Protocol.DGPS)
                    .identifiers(getIdentifierCollection().copyOf()).details(dgps.toString()).build());
            }
            getIdentifierCollection().remove(IdentifierClass.USER);
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DGPS;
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
        return "DGPS frames " + mFrames + "\nReference positions " + mPositions;
    }
}
