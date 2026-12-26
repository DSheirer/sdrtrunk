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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.m17.message.BERTFrame;
import io.github.dsheirer.module.decode.m17.message.EndOfTransmission;
import io.github.dsheirer.module.decode.m17.message.GNSSPosition;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.m17.message.M17Message;
import io.github.dsheirer.module.decode.m17.message.MetaText;
import io.github.dsheirer.module.decode.m17.message.Packet;
import io.github.dsheirer.module.decode.m17.message.PacketFrame;
import io.github.dsheirer.module.decode.m17.message.StreamFrame;
import io.github.dsheirer.protocol.Protocol;
import java.util.Set;
import java.util.TreeSet;

/**
 * M17 decoder state.  Tracks each stream transmission as a call event with the source and destination callsigns, and
 * produces an event for each packet, and a plottable GPS event for each position reported.
 */
public class M17DecoderState extends DecoderState
{
    private final Set<String> mSourcesHeard = new TreeSet<>();
    private final Set<String> mDestinationsHeard = new TreeSet<>();
    private final Set<Integer> mChannelAccessNumbersHeard = new TreeSet<>();
    private DecodeEvent mCurrentCallEvent;
    private LinkSetup mLinkSetup;
    private String mText;
    private String mLastPosition;
    private boolean mActive;

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.M17;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!(message instanceof M17Message m17) || !m17.isValid())
        {
            return;
        }

        switch(m17)
        {
            case LinkSetup linkSetup -> processLinkSetup(linkSetup);
            case StreamFrame streamFrame -> processStream(streamFrame);
            case MetaText metaText -> mText = metaText.getText();
            case PacketFrame _, BERTFrame _ -> continueState(State.DATA);
            case Packet packet -> processPacket(packet);
            case EndOfTransmission _ -> endTransmission(m17.getTimestamp());
            default ->
            {
            }
        }
    }

    private void continueState(State state)
    {
        mActive = true;
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, state));
    }

    private void processLinkSetup(LinkSetup linkSetup)
    {
        //A link setup frame starts a new transmission.  The previous transmission's end may not have been received.  A
        //late entry link setup from another source is also a new transmission.
        if(!linkSetup.isLateEntry() || (mLinkSetup != null && !mLinkSetup.getSource().equals(linkSetup.getSource())))
        {
            endCall(linkSetup.getTimestamp());
        }

        mLinkSetup = linkSetup;

        if(linkSetup.getSource().isValid())
        {
            getIdentifierCollection().update(linkSetup.getSource());
            mSourcesHeard.add(linkSetup.getSource().getValue());
        }

        if(linkSetup.getDestination().isValid())
        {
            getIdentifierCollection().update(linkSetup.getDestination());
            mDestinationsHeard.add(linkSetup.getDestination().getValue());
        }

        mChannelAccessNumbersHeard.add(linkSetup.getChannelAccessNumber());

        if(linkSetup.isStream())
        {
            updateCall(linkSetup.getTimestamp());
        }
        else
        {
            continueState(State.DATA);
        }

        GNSSPosition position = linkSetup.getPosition();

        if(position != null && position.isPositionValid())
        {
            processPosition(position, linkSetup.getTimestamp());
        }
    }

    private void processStream(StreamFrame frame)
    {
        if(mLinkSetup == null)
        {
            //Late entry: the source and content aren't known until the link setup is assembled
            continueState(State.ACTIVE);
        }
        else
        {
            updateCall(frame.getTimestamp());
        }

        if(frame.isEndOfStream())
        {
            endTransmission(frame.getTimestamp());
        }
    }

    /**
     * Starts or continues the call event for the stream
     */
    private void updateCall(long timestamp)
    {
        DecodeEventType type;
        State state;

        if(mLinkSetup.isVoice())
        {
            type = mLinkSetup.isEncrypted() ? DecodeEventType.CALL_ENCRYPTED : DecodeEventType.CALL;
            state = mLinkSetup.isEncrypted() ? State.ENCRYPTED : State.CALL;
        }
        else
        {
            type = mLinkSetup.isEncrypted() ? DecodeEventType.DATA_CALL_ENCRYPTED : DecodeEventType.DATA_CALL;
            state = State.DATA;
        }

        if(mCurrentCallEvent == null)
        {
            mCurrentCallEvent = DecodeEvent.builder(type, timestamp)
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.M17)
                .details(getDetails())
                .build();
        }
        else
        {
            mCurrentCallEvent.setIdentifierCollection(getIdentifierCollection().copyOf());
            mCurrentCallEvent.setDetails(getDetails());
            mCurrentCallEvent.update(timestamp);
        }

        broadcast(mCurrentCallEvent);
        continueState(state);
    }

    /**
     * Details for the current link setup
     */
    private String getDetails()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(mLinkSetup.isStream() ? mLinkSetup.getDataType() : "PACKET");
        sb.append(" CAN:").append(mLinkSetup.getChannelAccessNumber());

        if(mLinkSetup.isEncrypted())
        {
            sb.append(" ").append(mLinkSetup.getEncryptionDescription());
        }

        if(mLinkSetup.getOriginator() != null)
        {
            sb.append(" ORIGINATOR:").append(mLinkSetup.getOriginator());
        }

        if(mLinkSetup.getReflector() != null)
        {
            sb.append(" REFLECTOR:").append(mLinkSetup.getReflector());
        }

        if(mLinkSetup.isSigned())
        {
            sb.append(" SIGNED");
        }

        if(mText != null)
        {
            sb.append(" TEXT:").append(mText);
        }

        return sb.toString();
    }

    private void processPacket(Packet packet)
    {
        String text = packet.getText();
        broadcast(DecodeEvent.builder(text != null ? DecodeEventType.SMS : DecodeEventType.DATA_PACKET,
                packet.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(getIdentifierCollection().copyOf())
            .protocol(Protocol.M17)
            .details(text != null ? text : packet.getPacketProtocol() + " " + packet.getContent().length + " BYTES")
            .build());
        endTransmission(packet.getTimestamp());
    }

    /**
     * Creates a plottable GPS event for a position that differs from the previous position of the transmission.
     */
    private void processPosition(GNSSPosition position, long timestamp)
    {
        String details = position.toString();

        if(details.equals(mLastPosition))
        {
            return;
        }

        mLastPosition = details;
        broadcast(PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, timestamp)
            .channel(getCurrentChannel())
            .identifiers(getIdentifierCollection().copyOf())
            .protocol(Protocol.M17)
            .details(details)
            .location(position.getLocation())
            .heading(position.hasVelocity() ? position.getBearing() : 0)
            .speed(position.hasVelocity() ? position.getSpeed() : 0)
            .build());
    }

    private void endTransmission(long timestamp)
    {
        endCall(timestamp);

        if(mActive)
        {
            mActive = false;
            broadcast(new DecoderStateEvent(this, Event.END, State.IDLE));
        }
    }

    /**
     * Ends the current call event and clears the identifiers.
     */
    private void endCall(long timestamp)
    {
        if(mCurrentCallEvent != null)
        {
            mCurrentCallEvent.setDetails(getDetails());
            mCurrentCallEvent.end(timestamp);
            broadcast(mCurrentCallEvent);
            mCurrentCallEvent = null;
        }

        getIdentifierCollection().remove(IdentifierClass.USER);
        mLinkSetup = null;
        mText = null;
        mLastPosition = null;
    }

    @Override
    public void reset()
    {
        super.reset();
        mSourcesHeard.clear();
        mDestinationsHeard.clear();
        mChannelAccessNumbersHeard.clear();
        resetState();
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        endCall(System.currentTimeMillis());
        mActive = false;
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
        ActivitySummary summary = new ActivitySummary("M17");
        summary.section("Channel Access Numbers");
        summary.text(mChannelAccessNumbersHeard.isEmpty() ? "None" : mChannelAccessNumbersHeard.toString());
        summary.section("Destinations");
        summary.text(mDestinationsHeard.isEmpty() ? "None" : String.join(", ", mDestinationsHeard));
        summary.section("Sources");
        summary.text(mSourcesHeard.isEmpty() ? "None" : String.join(", ", mSourcesHeard));
        return summary.toString();
    }
}
