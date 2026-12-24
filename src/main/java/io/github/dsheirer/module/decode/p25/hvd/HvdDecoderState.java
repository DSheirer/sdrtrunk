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

package io.github.dsheirer.module.decode.p25.hvd;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;

/**
 * Shows the data channel state while frames are detected. There are no decode events, since only the
 * content of the idle message is known.
 */
public class HvdDecoderState extends DecoderState
{
    private int mFrames;
    private int mMessages;
    private int mFailed;
    private HvdPayload mIdle;

    /** A frame sync identifies this high speed data signal, before any of the frame's slots is complete. */
    public void syncDetected()
    {
        mFrames++;
        broadcastData();
    }

    private void broadcastData()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.DECODE, State.DATA));
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof HvdMessage hvd)
        {
            mMessages++;

            if(hvd.getPayload() == null)
            {
                mFailed++;
            }
            else if(hvd.getPayload().getRfssStatus() != null)
            {
                mIdle = hvd.getPayload();
            }

            //Slots follow a sync, and are the only indication of it when viewing a bitstream recording
            broadcastData();
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.P25_HVD;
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
        StringBuilder sb = new StringBuilder();
        sb.append("P25 HVD\nFrame syncs ").append(mFrames);
        sb.append("\nBlock messages ").append(mMessages);
        sb.append("\nUncorrectable messages ").append(mFailed);

        if(mIdle != null)
        {
            sb.append("\nNAC ").append(mIdle.getNAC());
            sb.append("\nSystem ").append(mIdle.getRfssStatus().getSystem());
            sb.append("\nRFSS ").append(mIdle.getRfssStatus().getRFSS());
            sb.append("\nSite ").append(mIdle.getRfssStatus().getSite());
            sb.append("\nControl channel ").append(mIdle.getRfssStatus().getChannel());
        }

        return sb.toString();
    }
}
