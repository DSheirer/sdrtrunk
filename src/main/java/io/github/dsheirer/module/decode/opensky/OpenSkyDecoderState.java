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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.TimeslotDecoderState;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyIpAddress;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkySiteIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import io.github.dsheirer.module.decode.opensky.message.CallsignBroadcast;
import io.github.dsheirer.module.decode.opensky.message.OpenSkyLinkMessage;
import io.github.dsheirer.module.decode.opensky.message.RegistrationAccept;
import io.github.dsheirer.module.decode.opensky.message.ServiceMessage;
import io.github.dsheirer.module.decode.opensky.message.SiteBroadcast;
import io.github.dsheirer.module.decode.opensky.message.SiteInformation;
import io.github.dsheirer.module.decode.opensky.message.TeiAssignment;
import io.github.dsheirer.module.decode.opensky.message.TeiRemoval;
import io.github.dsheirer.protocol.Protocol;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tracks the calls in one of the four timeslots.  The timeslot is in the data state between calls, while slots are
 * detected.  Each instance receives the messages of all timeslots, since any slot can end a call by its time.
 */
public class OpenSkyDecoderState extends TimeslotDecoderState
{
    /** A call ends when its timeslot has no voice packet or call header for this many milliseconds, about 24 slots. */
    static final long CALL_TIMEOUT = 700;
    /** Interval to send a site's unchanged location again, which restores it after the map's tracks are deleted. */
    static final long LOCATION_INTERVAL = 600_000;
    private Call mCall;
    private OpenSkyVoicePacket mUnconfirmed;
    private long mUnconfirmedTime;
    private final Map<String,String> mUnits = new TreeMap<>();
    private final Map<Integer,String> mSites = new TreeMap<>();
    private final Map<Integer,PlottableDecodeEvent> mLocations = new HashMap<>();
    /** Equipment identifiers and IP addresses of the units with a data link, by temporary equipment identifier (TEI) */
    private final Map<Integer,String> mEquipment = new HashMap<>();
    private final Map<Integer,OpenSkyIpAddress> mAddresses = new HashMap<>();
    private int mRegistrations;
    private String mCallsign = "";
    private int mSyncs;
    private int mSlots;
    private int mPredicted;
    private int mCallCount;

    private static class Call
    {
        private final OpenSkyVocoderDetector mDetector = new OpenSkyVocoderDetector();
        private DecodeEvent mEvent;
        private OpenSkyCallHeader mHeader;
        /** Indicates that the group is known, from the call header or a slot header */
        private boolean mGroup;
        /** Call number, or zero before the first voice packets */
        private int mNumber;
        private long mLast;
        /** True when the header arrived after the most recent voice packet, so it can belong to a following call */
        private boolean mHeaderLast;
    }

    /**
     * Constructs an instance
     * @param timeslot 1 to 4
     */
    public OpenSkyDecoderState(int timeslot)
    {
        super(timeslot);
    }

    /** A slot sync identifies the signal, before the slot is complete. */
    public void syncDetected()
    {
        mSyncs++;
        broadcastData();
    }

    /** Reports the data state, unless there is a call. */
    private void broadcastData()
    {
        if(mCall == null)
        {
            broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.DECODE, State.DATA, getTimeslot()));
        }
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof OpenSkyMessage slot)
        {
            mSlots++;

            if(slot.isPredicted())
            {
                mPredicted++;
            }

            if(!slot.isContiguous())
            {
                //The timeslot numbers can have changed
                endCall();
                mUnconfirmed = null;
            }

            process(slot);
            //Slots follow a sync, and are the only indication of it when viewing a bitstream recording
            broadcastData();
        }
        else if(message instanceof SyncLossMessage)
        {
            endCall();
            mUnconfirmed = null;
        }
    }

    private void process(OpenSkyMessage slot)
    {
        long timestamp = slot.getTimestamp();

        if(mCall != null && timestamp - mCall.mLast > CALL_TIMEOUT)
        {
            endCall();
        }

        if(slot.getTimeslot() == getTimeslot())
        {
            if(slot.getCallHeader() != null)
            {
                process(slot.getCallHeader(), timestamp);
            }
            else if(slot.getVoicePacket() != null)
            {
                process(slot.getVoicePacket(), slot.getHeader(), timestamp);
            }
        }

        //Every timeslot's state receives the link frames, which aren't sent in a call's timeslot, and only one uses them
        if(getTimeslot() == 1)
        {
            slot.getLinkFrames().forEach(frame -> process(frame, timestamp));
        }
    }

    private void process(OpenSkyLinkFrame frame, long timestamp)
    {
        OpenSkyLinkMessage message = frame.getMessage();

        switch(message)
        {
            case SiteInformation site ->
            {
                processLocation(site, timestamp);

                //The site's own broadcast.  The neighbor broadcasts have the same fields for other sites.
                if(site instanceof SiteBroadcast)
                {
                    String location = site.getLocation();
                    mSites.put(site.getSite(), site.getSiteName() + " CHANNELS " + site.getChannels() +
                        (location.isEmpty() ? "" : " LOCATION " + location));
                }
            }
            case CallsignBroadcast callsign -> mCallsign = callsign.getCallsign();
            case TeiAssignment assignment ->
            {
                mEquipment.put(assignment.getTei(), assignment.getEquipmentId());
                mAddresses.remove(assignment.getTei());
            }
            case TeiRemoval removal ->
            {
                mEquipment.remove(removal.getTei());
                mAddresses.remove(removal.getTei());
            }
            case RegistrationAccept registration ->
            {
                mAddresses.put(frame.getTei(), registration.getAddress());
                broadcastRegistration(DecodeEventType.REGISTER, frame.getTei(), timestamp);
                mRegistrations++;
            }
            case ServiceMessage service when service.isSignOff() ->
            {
                broadcastRegistration(DecodeEventType.DEREGISTER, frame.getTei(), timestamp);
                mAddresses.remove(frame.getTei());
            }
            case null, default ->
            {
            }
        }
    }

    /** Sends a registration event for a unit's data link. */
    private void broadcastRegistration(DecodeEventType type, int tei, long timestamp)
    {
        String equipment = mEquipment.get(tei);
        broadcast(DecodeEvent.builder(type, timestamp)
            .channel(getCurrentChannel())
            .protocol(Protocol.OPENSKY)
            .identifiers(getIdentifiers(mAddresses.get(tei)))
            .details("DATA LINK TEI:" + tei + (equipment == null ? "" : " EQUIPMENT:" + equipment))
            .build());
    }

    /**
     * Identifiers for an event that isn't a call, without the units of a call in progress
     * @param from identifier or null
     */
    private IdentifierCollection getIdentifiers(Identifier from)
    {
        MutableIdentifierCollection identifiers =
            new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers(), getTimeslot());
        identifiers.remove(IdentifierClass.USER);

        if(from != null)
        {
            identifiers.update(from);
        }

        return identifiers.copyOf();
    }

    /**
     * Sends the location of the site, or of a neighbor site, to plot on the map.  The broadcasts repeat about every
     * second, so a location is sent when it's new or changed, and then at intervals.
     */
    private void processLocation(SiteInformation site, long timestamp)
    {
        GeoPosition position = site.getPosition();

        if(position == null)
        {
            return;
        }

        PlottableDecodeEvent previous = mLocations.get(site.getSite());

        if(previous != null && Math.abs(timestamp - previous.getTimeStart()) < LOCATION_INTERVAL &&
            previous.getLocation().getLatitude() == position.getLatitude() &&
            previous.getLocation().getLongitude() == position.getLongitude())
        {
            return;
        }

        PlottableDecodeEvent event = PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, timestamp)
            .channel(getCurrentChannel())
            .protocol(Protocol.OPENSKY)
            .identifiers(getIdentifiers(new OpenSkySiteIdentifier(site.getSite())))
            .location(position)
            .details(site.toString())
            .build();
        mLocations.put(site.getSite(), event);
        broadcast(event);
    }

    private void process(OpenSkyCallHeader header, long timestamp)
    {
        mUnits.put(header.formattedUnitId(), header.alias());

        if(mCall == null || (mCall.mHeader != null && !mCall.mHeader.equals(header)))
        {
            start(timestamp, 0, header);
        }
        else if(mCall.mHeader == null)
        {
            setHeader(header);
        }

        mCall.mHeaderLast = true;
        update(timestamp);
    }

    private void process(OpenSkyVoicePacket voice, OpenSkyHeader slotHeader, long timestamp)
    {
        OpenSkyVoicePacket first = null;

        if(mCall == null || mCall.mNumber != voice.getCallNumber())
        {
            //Noise can pass error correction as a single voice packet, so confirm a new call number with a second one
            boolean confirmed = mUnconfirmed != null && mUnconfirmed.getCallNumber() == voice.getCallNumber() &&
                timestamp - mUnconfirmedTime <= CALL_TIMEOUT;

            if(!confirmed)
            {
                mUnconfirmed = voice;
                mUnconfirmedTime = timestamp;
                return;
            }

            first = mUnconfirmed;

            if(mCall == null)
            {
                start(mUnconfirmedTime, voice.getCallNumber(), null);
            }
            else if(mCall.mNumber == 0)
            {
                mCall.mNumber = voice.getCallNumber();
            }
            else
            {
                //A header from the same unit after the previous call's voice also identifies this call
                start(mUnconfirmedTime, voice.getCallNumber(), mCall.mHeaderLast ? mCall.mHeader : null);
            }
        }

        if(first != null)
        {
            mCall.mDetector.add(first);
        }

        mUnconfirmed = null;
        mCall.mDetector.add(voice);
        mCall.mHeaderLast = false;

        //Identifies the group when the call header wasn't received.  The slot header can be for the other timeslot's call.
        if(!mCall.mGroup && slotHeader.isValid() && slotHeader.getCallNumber() == voice.getCallNumber())
        {
            mCall.mGroup = true;
            getIdentifierCollection().update(new OpenSkyTalkgroupIdentifier(slotHeader.getGroup()));
        }

        update(timestamp);
    }

    /** Starts a call, and ends the timeslot's current call. */
    private void start(long timestamp, int number, OpenSkyCallHeader header)
    {
        endCall();
        mCall = new Call();
        mCall.mNumber = number;
        mCall.mEvent = DecodeEvent.builder(DecodeEventType.CALL, timestamp)
            .channel(getCurrentChannel())
            .protocol(Protocol.OPENSKY)
            .timeslot(getTimeslot())
            .build();
        mCallCount++;

        if(header != null)
        {
            setHeader(header);
        }
    }

    /** Sets the header, and sends the identifiers to the audio module and the channel state. */
    private void setHeader(OpenSkyCallHeader header)
    {
        mCall.mHeader = header;
        mCall.mGroup = true;
        header.identifiers().forEach(getIdentifierCollection()::update);
    }

    private void update(long timestamp)
    {
        DecodeEvent event = mCall.mEvent;
        OpenSkyCallHeader header = mCall.mHeader;
        mCall.mLast = timestamp;
        event.setIdentifierCollection(getIdentifierCollection().copyOf());
        event.setDecodeEventType(mCall.mGroup ? DecodeEventType.CALL_GROUP : DecodeEventType.CALL);
        event.setDetails((mCall.mNumber == 0 ? "NO VOICE" : "CALL NUMBER:" + mCall.mNumber) +
            (header == null || header.alias().isEmpty() ? "" : " UNIT:" + header.alias()) +
            (mCall.mDetector.getVocoder() == OpenSkyVocoderDetector.Vocoder.OLDER ? " NO AUDIO - OLDER VOCODER" : ""));
        event.update(timestamp);
        broadcast(event);
        //Opens the audio squelch
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.CONTINUATION, State.CALL, getTimeslot()));
    }

    /** Ends the call, if there is one, and closes the audio squelch before removing the call's identifiers. */
    private void endCall()
    {
        if(mCall != null)
        {
            mCall = null;
            broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.END, State.FADE, getTimeslot()));
            getIdentifierCollection().remove(IdentifierClass.USER);
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.OPENSKY;
    }

    @Override
    public void init()
    {
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        mCall = null;
        mUnconfirmed = null;
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == DecoderStateEvent.Event.REQUEST_RESET && event.getTimeslot() == getTimeslot())
        {
            resetState();
        }
    }

    /** Activity of the timeslot.  The first timeslot includes the activity of the channel. */
    @Override
    public String getActivitySummary()
    {
        StringBuilder sb = new StringBuilder();

        if(getTimeslot() == 1)
        {
            sb.append("OpenSky\nSlot syncs ").append(mSyncs).append("\nSlot messages ").append(mSlots)
                .append("\nSlots without a sync ").append(mPredicted).append("\nData registrations ").append(mRegistrations)
                .append("\nCallsign ").append(mCallsign.isEmpty() ? "not received" : mCallsign)
                .append("\nSites");
            mSites.forEach((id, site) -> sb.append("\n  ").append(id).append(' ').append(site));
            sb.append('\n');
        }

        sb.append("Timeslot ").append(getTimeslot()).append("\nCalls ").append(mCallCount).append("\nUnits");
        mUnits.forEach((id, alias) -> sb.append("\n  ").append(id).append(' ').append(alias));
        return sb.append('\n').toString();
    }
}
