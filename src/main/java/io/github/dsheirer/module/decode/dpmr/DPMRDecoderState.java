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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRRadioIdentifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRTalkgroupIdentifier;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.MessageFrame;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastSystemIdentity;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastAloha;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastGotoChannel;
import io.github.dsheirer.module.decode.dpmr.message.data.NMEALocation;
import io.github.dsheirer.module.decode.dpmr.message.data.ShortData;
import io.github.dsheirer.module.decode.dpmr.message.data.SlowData;
import io.github.dsheirer.module.decode.dpmr.message.header.Acknowledgement;
import io.github.dsheirer.module.decode.dpmr.message.header.Ahoy;
import io.github.dsheirer.module.decode.dpmr.message.header.AmbienceListening;
import io.github.dsheirer.module.decode.dpmr.message.header.CallDiversionHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.CommunicationsStartHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.ConnectionRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.DisconnectRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.HeaderMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.RandomAccessRequest;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusPollingRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusPollingResponseHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.CallAddressTracker;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.DataPayload;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.module.decode.dpmr.message.payload.VoicePayload;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.protocol.Protocol;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * dPMR decoder state: tracks calls (voice and data superframe transmissions) and produces decode events for the
 * signalling (connection requests, acknowledgements, status, short data, etc.).
 */
public class DPMRDecoderState extends DecoderState
{
    private final CallAddressTracker mCallAddressTracker = new CallAddressTracker();
    private final Set<Integer> mChannelCodesHeard = new TreeSet<>();
    private final Set<Integer> mSystemCodesHeard = new TreeSet<>();
    private final Set<String> mRadiosHeard = new TreeSet<>();
    private final Set<String> mTalkgroupsHeard = new TreeSet<>();
    private final Map<Integer, GeoPosition> mLastLocations = new HashMap<>();
    private DecodeEvent mCurrentCallEvent;
    private CommunicationMode mCurrentMode;
    private boolean mCurrentEmergency;
    private HeaderMessage mPendingStatusHeader;

    /**
     * Constructs an instance
     */
    public DPMRDecoderState()
    {
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DPMR;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!(message instanceof DPMRMessage dpmr) || !dpmr.isValid())
        {
            return;
        }

        if(dpmr instanceof MessageFrame frame && frame.getChannelCode() >= 0)
        {
            mChannelCodesHeard.add(frame.getChannelCode());
        }

        switch(dpmr)
        {
            case CommunicationsStartHeader header -> processCallHeader(header);
            case ControlChannel controlChannel -> processControlChannel(controlChannel);
            case VoicePayload voice -> updateCall(voice.getTimestamp());
            case DataPayload data -> updateCall(data.getTimestamp());
            case EndFrame end -> processEnd(end);
            case DisconnectRequestHeader disconnect ->
            {
                endCall(disconnect.getTimestamp());
                event(DecodeEventType.CALL_END, disconnect, "DISCONNECT REQUEST");
            }
            case StatusDeliveryHeader status -> mPendingStatusHeader = status;
            case StatusPollingResponseHeader status -> mPendingStatusHeader = status;
            case StatusPollingRequestHeader poll -> event(DecodeEventType.QUERY, poll, "STATUS POLL");
            case ConnectionRequestHeader request -> event(DecodeEventType.REQUEST, request,
                "CONNECTION REQUEST MODE:" + request.getCommunicationMode());
            case Acknowledgement ack -> event(DecodeEventType.ACKNOWLEDGE, ack, ack.getAcknowledgementType() +
                (ack.getReason() != null ? " " + ack.getReason() : ""));
            case CallDiversionHeader diversion -> event(DecodeEventType.FUNCTION, diversion, "CALL DIVERSION");
            case AmbienceListening ambience -> event(DecodeEventType.COMMAND, ambience,
                "AMBIENCE LISTENING " + ambience.getTransmitTime() + "s");
            case Ahoy ahoy -> event(DecodeEventType.QUERY, ahoy, "AHOY " + ahoy.getService());
            case RandomAccessRequest request -> event(DecodeEventType.REQUEST, request,
                "RANDOM ACCESS " + request.getService());
            case BroadcastGotoChannel gotoChannel -> event(DecodeEventType.CALL_GROUP, gotoChannel,
                "GOTO CHANNEL " + ActivitySummary.mhz(gotoChannel.getReceiveFrequency()) + " MODE:" +
                    gotoChannel.getCommunicationMode());
            case BroadcastAloha aloha -> mSystemCodesHeard.add(aloha.getSystemIdentityCode());
            case SysCastSystemIdentity identity -> mSystemCodesHeard.add(identity.getSystemIdentityCode());
            case NMEALocation location -> processLocation(location);
            case ShortData shortData -> event(DecodeEventType.SDM, shortData, shortData.isText() ?
                shortData.getFormat() + " " + shortData.getText() : shortData.getFormat() + " DATA");
            case SlowData slowData -> event(DecodeEventType.SDM, slowData, "SLOW DATA " + slowData.getText());
            default ->
            {
                //No state for the remaining messages
            }
        }
    }

    /**
     * Starts or updates the call from a communications start header.
     */
    private void processCallHeader(CommunicationsStartHeader header)
    {
        if(header.isPowersave())
        {
            //Powersave (wake-up) headers precede the call header
            return;
        }

        DPMRTalkgroupIdentifier to = header.getCalledParty();
        DPMRRadioIdentifier from = header.getCallingParty();

        if(mCurrentCallEvent != null && !isCurrentCall(to.getValue(), from.getValue()))
        {
            endCall(header.getTimestamp());
        }

        mCurrentMode = header.getCommunicationMode();
        mCurrentEmergency = header.isEmergency();
        updateIdentifiers(to, from);
        updateCall(header.getTimestamp());
    }

    /**
     * Updates the call from a control channel: the address fragments identify a call that started before the header
     * was received.
     */
    private void processControlChannel(ControlChannel controlChannel)
    {
        mCallAddressTracker.update(controlChannel);
        mCurrentMode = controlChannel.getCommunicationMode();
        mCurrentEmergency |= controlChannel.isEmergency();

        if(mCallAddressTracker.hasCalledParty() && mCallAddressTracker.hasCallingParty())
        {
            int to = mCallAddressTracker.getCalledParty();
            int from = mCallAddressTracker.getCallingParty();

            if(mCurrentCallEvent != null && !isCurrentCall(to, from))
            {
                endCall(controlChannel.getTimestamp());
                mCallAddressTracker.update(controlChannel);
            }

            updateIdentifiers(DPMRTalkgroupIdentifier.createTo(to), DPMRRadioIdentifier.createFrom(from));
        }

        updateCall(controlChannel.getTimestamp());
    }

    /**
     * Indicates if the called and calling party addresses match the current call.
     */
    private boolean isCurrentCall(int to, int from)
    {
        IdentifierCollection identifiers = mCurrentCallEvent.getIdentifierCollection();
        Identifier currentTo = identifiers.getToIdentifier();
        Identifier currentFrom = identifiers.getFromIdentifier();
        return (currentTo == null || currentTo.getValue().equals(to)) &&
            (currentFrom == null || currentFrom.getValue().equals(from));
    }

    /**
     * Updates the current identifiers with the call parties.
     */
    private void updateIdentifiers(DPMRTalkgroupIdentifier to, DPMRRadioIdentifier from)
    {
        getIdentifierCollection().update(to);
        getIdentifierCollection().update(from);
        mTalkgroupsHeard.add(DPMRAddress.format(to.getValue()));
        mRadiosHeard.add(DPMRAddress.format(from.getValue()));
    }

    /**
     * Starts or continues the current call.
     */
    private void updateCall(long timestamp)
    {
        boolean data = mCurrentMode != null && !mCurrentMode.isVoice();
        DecodeEventType type = data ? DecodeEventType.DATA_CALL : DecodeEventType.CALL_GROUP;

        if(mCurrentCallEvent == null)
        {
            mCurrentCallEvent = DecodeEvent.builder(type, timestamp)
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.DPMR)
                .details(getCallDetails())
                .build();
        }
        else
        {
            mCurrentCallEvent.setDecodeEventType(type);
            mCurrentCallEvent.setIdentifierCollection(getIdentifierCollection().copyOf());
            mCurrentCallEvent.setDetails(getCallDetails());
            mCurrentCallEvent.update(timestamp);
        }

        broadcast(mCurrentCallEvent);
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, data ? State.DATA : State.CALL));
    }

    /**
     * Details for the current call.
     */
    private String getCallDetails()
    {
        StringBuilder sb = new StringBuilder();

        if(mCurrentMode != null)
        {
            sb.append(mCurrentMode);
        }

        if(mCurrentEmergency)
        {
            sb.append(sb.isEmpty() ? "" : " ").append("EMERGENCY");
        }

        return sb.toString();
    }

    /**
     * Processes the end frame: ends the call, or reports the status for a status delivery.
     */
    private void processEnd(EndFrame end)
    {
        if(mPendingStatusHeader != null && end.hasStatus())
        {
            event(DecodeEventType.STATUS, mPendingStatusHeader, "STATUS:" + end.getStatus());
        }

        mPendingStatusHeader = null;

        if(mCurrentCallEvent != null)
        {
            endCall(end.getTimestamp());
            broadcast(new DecoderStateEvent(this, Event.END, State.IDLE));
        }
    }

    /**
     * Broadcasts a decode event for a signalling message, with the message's identifiers.
     */
    private void event(DecodeEventType type, DPMRMessage message, String details)
    {
        broadcast(DecodeEvent.builder(type, message.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(getEventIdentifiers(message))
            .protocol(Protocol.DPMR)
            .details(details)
            .build());
    }

    /**
     * Identifiers for an event: the decoder's configuration identifiers (ie channel, alias list) with the message's
     * identifiers in place of the current call's user identifiers.  Adds the message's radios to the radios heard.
     */
    private IdentifierCollection getEventIdentifiers(DPMRMessage message)
    {
        MutableIdentifierCollection collection = new MutableIdentifierCollection(getIdentifierCollection()
            .getIdentifiers());
        collection.remove(IdentifierClass.USER);

        for(Identifier identifier : message.getIdentifiers())
        {
            collection.update(identifier);

            if(identifier instanceof DPMRRadioIdentifier radio)
            {
                mRadiosHeard.add(DPMRAddress.format(radio.getValue()));
            }
        }

        return collection.copyOf();
    }

    /**
     * Broadcasts a location event: a plottable (map) event for a valid, unencrypted fix, otherwise a GPS event with the
     * reason it is not plotted.  A position that repeats the radio's previous position is not broadcast again.
     */
    private void processLocation(NMEALocation location)
    {
        if(!location.isPositionValid())
        {
            event(DecodeEventType.GPS, location, location.getDetails());
            return;
        }

        IdentifierCollection identifiers = getEventIdentifiers(location);
        Identifier from = identifiers.getFromIdentifier();
        int radio = from instanceof DPMRRadioIdentifier radioIdentifier ? radioIdentifier.getValue() : -1;

        if(location.getLocation().equals(mLastLocations.get(radio)))
        {
            return;
        }

        mLastLocations.put(radio, location.getLocation());

        PlottableDecodeEvent.PlottableDecodeEventBuilder builder = PlottableDecodeEvent
            .plottableBuilder(DecodeEventType.GPS, location.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(identifiers)
            .protocol(Protocol.DPMR)
            .details(location.getDetails())
            .location(location.getLocation());

        if(location.hasTimeSpeedCourse())
        {
            builder.heading(location.getCourse()).speed(location.getSpeed());
        }

        broadcast(builder.build());
    }

    /**
     * Ends the current call.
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
        mCallAddressTracker.reset();
        mCurrentMode = null;
        mCurrentEmergency = false;
    }

    @Override
    public void reset()
    {
        super.reset();
        mChannelCodesHeard.clear();
        mSystemCodesHeard.clear();
        mRadiosHeard.clear();
        mTalkgroupsHeard.clear();
        mLastLocations.clear();
        resetState();
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        endCall(System.currentTimeMillis());
        mPendingStatusHeader = null;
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
        ActivitySummary summary = new ActivitySummary("dPMR");
        summary.section("Channel Codes");
        summary.text(mChannelCodesHeard.isEmpty() ? "None" : mChannelCodesHeard.toString());

        if(!mSystemCodesHeard.isEmpty())
        {
            summary.section("System Identity Codes");
            summary.text(mSystemCodesHeard.toString());
        }

        summary.section("Called Parties");
        summary.text(mTalkgroupsHeard.isEmpty() ? "None" : String.join(", ", mTalkgroupsHeard));
        summary.section("Calling Parties");
        summary.text(mRadiosHeard.isEmpty() ? "None" : String.join(", ", mRadiosHeard));
        return summary.toString();
    }
}
