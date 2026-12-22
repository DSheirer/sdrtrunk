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

package io.github.dsheirer.module.decode.dstar;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.PositionData;
import io.github.dsheirer.module.decode.dstar.message.TextMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.protocol.Protocol;
import java.util.Set;
import java.util.TreeSet;

/**
 * D-STAR conventional (repeater or simplex) decoder state.  Tracks each transmission as a call event, with the source
 * and destination callsigns, and produces a plottable GPS event for each position that a station reports.
 */
public class DSTARDecoderState extends DecoderState
{
    private final Set<String> mCallsignsHeard = new TreeSet<>();
    private final Set<String> mRepeatersHeard = new TreeSet<>();
    private DecodeEvent mCurrentCallEvent;
    private HeaderMessage mCurrentHeader;
    private String mCurrentText;
    private PositionData mLastPosition;

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DSTAR;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof HeaderMessage header)
        {
            //A new transmission can follow without an end pattern (ie end pattern not received)
            if(!header.isSlowData())
            {
                endCall(header.getTimestamp());
            }

            if(header.isValid())
            {
                processHeader(header);
            }

            updateCall(header.getTimestamp());
        }
        else if(message instanceof VoiceFrame voice)
        {
            updateCall(voice.getTimestamp());
        }
        else if(message instanceof TextMessage text)
        {
            mCurrentText = text.getText();
            updateCall(text.getTimestamp());
        }
        else if(message instanceof PositionData position)
        {
            processPosition(position);
        }
        else if((message instanceof EndOfTransmission || message instanceof SyncLossMessage) &&
            mCurrentCallEvent != null)
        {
            endCall(message.getTimestamp());
            broadcast(new DecoderStateEvent(this, Event.END, State.IDLE));
        }
    }

    /**
     * Updates the identifiers from a valid header
     */
    private void processHeader(HeaderMessage header)
    {
        mCurrentHeader = header;

        if(header.getSource().isValid())
        {
            getIdentifierCollection().update(header.getSource());
            mCallsignsHeard.add(header.getSource().getValue());
        }

        if(header.getDestination().isValid())
        {
            getIdentifierCollection().update(header.getDestination());
        }

        if(header.isRepeater())
        {
            addRepeater(header.getDepartureRepeater());
            addRepeater(header.getDestinationRepeater());
        }
    }

    private void addRepeater(String repeater)
    {
        if(!repeater.isEmpty())
        {
            mRepeatersHeard.add(repeater);
        }
    }

    /**
     * Starts or continues the call event for the transmission.
     */
    private void updateCall(long timestamp)
    {
        boolean data = mCurrentHeader != null && mCurrentHeader.isData();
        DecodeEventType type = data ? DecodeEventType.DATA_CALL : DecodeEventType.CALL;

        if(mCurrentCallEvent == null)
        {
            mCurrentCallEvent = DecodeEvent.builder(type, timestamp)
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.DSTAR)
                .details(getDetails())
                .build();
        }
        else
        {
            mCurrentCallEvent.setDecodeEventType(type);
            mCurrentCallEvent.setIdentifierCollection(getIdentifierCollection().copyOf());
            mCurrentCallEvent.setDetails(getDetails());
            mCurrentCallEvent.update(timestamp);
        }

        broadcast(mCurrentCallEvent);
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, data ? State.DATA : State.CALL));
    }

    /**
     * Details for the current call event.
     */
    private String getDetails()
    {
        StringBuilder sb = new StringBuilder();

        if(mCurrentHeader != null)
        {
            sb.append(mCurrentHeader.isRepeater() ? "REPEATER" : "DIRECT");
            append(sb, "RPT1", mCurrentHeader.getDepartureRepeater());
            append(sb, "RPT2", mCurrentHeader.getDestinationRepeater());
            append(sb, "SUFFIX", mCurrentHeader.getSourceSuffix());
        }

        append(sb, "TEXT", mCurrentText);
        return sb.toString();
    }

    private static void append(StringBuilder sb, String label, String value)
    {
        if(value != null && !value.isEmpty())
        {
            sb.append(sb.isEmpty() ? "" : " ").append(label).append(":").append(value);
        }
    }

    /**
     * Creates a plottable GPS event, once per position per call.
     */
    private void processPosition(PositionData position)
    {
        if(!position.hasLocation() || (mLastPosition != null &&
            mLastPosition.getLocation().getLatitude() == position.getLocation().getLatitude() &&
            mLastPosition.getLocation().getLongitude() == position.getLocation().getLongitude()))
        {
            return;
        }

        mLastPosition = position;
        broadcast(PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, position.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(getIdentifierCollection().copyOf())
            .protocol(Protocol.DSTAR)
            .details(position.getText())
            .location(position.getLocation())
            .build());
    }

    /**
     * Ends the current call event and clears the call identifiers.
     */
    private void endCall(long timestamp)
    {
        if(mCurrentCallEvent != null)
        {
            mCurrentCallEvent.end(timestamp);
            broadcast(mCurrentCallEvent);
            mCurrentCallEvent = null;
        }

        getIdentifierCollection().remove(IdentifierClass.USER);
        mCurrentHeader = null;
        mCurrentText = null;
        mLastPosition = null;
    }

    @Override
    public void reset()
    {
        super.reset();
        mCallsignsHeard.clear();
        mRepeatersHeard.clear();
        resetState();
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        endCall(System.currentTimeMillis());
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == Event.REQUEST_RESET)
        {
            resetState();
        }
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("D-STAR");
        summary.section("Repeaters");
        summary.text(mRepeatersHeard.isEmpty() ? "None" : String.join(", ", mRepeatersHeard));
        summary.section("Callsigns");

        for(String callsign : mCallsignsHeard)
        {
            summary.text(callsign);
        }

        return summary.toString();
    }
}
