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
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyIpAddress;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyPatchGroup;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkySiteIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import io.github.dsheirer.module.decode.opensky.message.CallsignBroadcast;
import io.github.dsheirer.module.decode.opensky.message.LinkMessage;
import io.github.dsheirer.module.decode.opensky.message.RegistrationAccept;
import io.github.dsheirer.module.decode.opensky.message.ServiceMessage;
import io.github.dsheirer.module.decode.opensky.message.SiteBroadcast;
import io.github.dsheirer.module.decode.opensky.message.SiteInformation;
import io.github.dsheirer.module.decode.opensky.message.TalkgroupSetBroadcast;
import io.github.dsheirer.module.decode.opensky.message.TalkgroupSetShortBroadcast;
import io.github.dsheirer.module.decode.opensky.message.TeiAssignment;
import io.github.dsheirer.module.decode.opensky.message.TeiRemoval;
import io.github.dsheirer.protocol.Protocol;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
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
    /**
     * Longest time, in milliseconds, between a unit's data link frame and its repeat.  The site repeats a frame every five
     * seconds until the unit acknowledges it.
     */
    static final long REPEAT_INTERVAL = 30_000;
    private Call mCall;
    private VoicePacket mUnconfirmed;
    private long mUnconfirmedTime;
    private final Map<String,String> mUnits = new TreeMap<>();
    private final Map<Integer,String> mSites = new TreeMap<>();
    private final Map<Integer,PlottableDecodeEvent> mLocations = new HashMap<>();
    /** Equipment identifiers and IP addresses of the units with a data link, by temporary equipment identifier (TEI) */
    private final Map<Integer,String> mEquipment = new HashMap<>();
    private final Map<Integer, OpenSkyIpAddress> mAddresses = new HashMap<>();
    /** Recent I frames to each unit, by TEI and then by send sequence number, to recognize a repeat */
    private final Map<Integer,Map<Integer,UnitFrame>> mUnitFrames = new HashMap<>();
    /** Talkgroups of each talkgroup set.  Every timeslot's state has them, for its calls. */
    private final Map<Integer,TalkgroupSetBroadcast> mTalkgroupSets = new TreeMap<>();
    /** Channels at the site, with their frequencies, by index, and the index of this channel, from the site broadcasts */
    private final Map<Integer,String> mChannels = new HashMap<>();
    private int mChannelIndex;
    /** Most recent call that this channel announced on each of the site's other channels, by index */
    private final Map<Integer,String> mOtherCalls = new TreeMap<>();
    private int mRegistrations;
    private String mCallsign = "";
    private int mSyncs;
    private int mSlots;
    private int mPredicted;
    private int mCallCount;
    private boolean mSceneOfIncident;

    private static class Call
    {
        private final VocoderDetector mDetector = new VocoderDetector();
        private DecodeEvent mEvent;
        private CallHeader mHeader;
        /** Group from the call header or a slot header, or zero when it isn't known */
        private int mGroup;
        /** Call number, or zero before the first voice packets */
        private int mNumber;
        private long mLast;
        /** True when the header arrived after the most recent voice packet, so it can belong to a following call */
        private boolean mHeaderLast;
        /** True once a slot header indicates that the call is an emergency, until the call ends */
        private boolean mEmergency;
        /** True once a voice packet is encrypted, until the call ends */
        private boolean mEncrypted;
        /** True when the voice packets are from scene of incident mode, where the call number is always the same */
        private boolean mSceneOfIncident;
    }

    /** I frame that was sent to a unit */
    private record UnitFrame(byte[] information, long timestamp)
    {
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
            mSceneOfIncident = slot.isSceneOfIncident();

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
            processOtherCall(slot.getHeader());
        }

        for(LinkMessage message : slot.getLinkMessages())
        {
            int group;
            if(message instanceof TalkgroupSetBroadcast set)
            {
                group = set.getGroup();
                mTalkgroupSets.put(group, set);
            }
            else if(message instanceof TalkgroupSetShortBroadcast removal &&
                removal.matches(mTalkgroupSets.get(removal.getGroup())))
            {
                group = removal.getGroup();
                mTalkgroupSets.remove(group);
            }
            else
            {
                continue;
            }

            //A set can be announced or withdrawn while this call is active.
            if(mCall != null && mCall.mGroup == group)
            {
                setGroup(group);
            }
        }
    }

    /** Remembers a call that the slot header announces on another of the site's channels. */
    private void processOtherCall(Header header)
    {
        if(header.isValid() && header.getCallNumber() > 0 && mChannelIndex > 0 &&
            header.getCallChannel() != mChannelIndex && mChannels.containsKey(header.getCallChannel()))
        {
            mOtherCalls.put(header.getCallChannel(), "CALL NUMBER:" + header.getCallNumber() + " GROUP:" +
                header.getGroup() + (header.isEmergency() ? " EMERGENCY" : ""));
        }
    }

    /**
     * Indicates that a frame repeats a recent I frame to the unit: the same send sequence number and information.  The site
     * can send the unit's next frame before the repeat, and the receive sequence number can be higher in the repeat.
     */
    private boolean isRepeat(LinkFrame frame, long timestamp)
    {
        switch(frame.getType())
        {
            case I ->
            {
                Map<Integer,UnitFrame> recent = mUnitFrames.computeIfAbsent(frame.getTei(), tei -> new HashMap<>());
                recent.values().removeIf(previous -> Math.abs(timestamp - previous.timestamp()) > REPEAT_INTERVAL);
                UnitFrame current = new UnitFrame(frame.getInformation(), timestamp);
                UnitFrame previous = recent.put(frame.getSendSequence(), current);
                return previous != null && Arrays.equals(previous.information(), current.information());
            }
            //The sequence numbers start again when a data link starts or ends
            case SABME, UA, DISC, DM -> mUnitFrames.remove(frame.getTei());
            default ->
            {
            }
        }

        return false;
    }

    private void process(LinkFrame frame, long timestamp)
    {
        if(isRepeat(frame, timestamp))
        {
            return;
        }

        LinkMessage message = frame.getMessage();

        switch(message)
        {
            case SiteInformation site ->
            {
                processLocation(site, timestamp);

                //The site's own broadcast.  The neighbor broadcasts have the same fields for other sites.
                if(site instanceof SiteBroadcast)
                {
                    String location = site.getLocation();
                    processChannels(site);
                    mSites.put(site.getSite(), site.getSiteName() + " CHANNELS " + site.getFormattedChannels() +
                        (location.isEmpty() ? "" : " LOCATION " + location));
                }
            }
            case CallsignBroadcast callsign -> mCallsign = callsign.getCallsign();
            case TeiAssignment assignment ->
            {
                mEquipment.put(assignment.getTei(), assignment.getEquipmentId());
                mAddresses.remove(assignment.getTei());
                mUnitFrames.remove(assignment.getTei());
            }
            case TeiRemoval removal ->
            {
                mEquipment.remove(removal.getTei());
                mAddresses.remove(removal.getTei());
                mUnitFrames.remove(removal.getTei());
            }
            case RegistrationAccept registration when registration.isAccepted() ->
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

    /** Updates the site's channels.  The broadcast lists the channel that sends it first. */
    private void processChannels(SiteInformation site)
    {
        List<String> channels = site.getFormattedChannels();
        List<Integer> indexes = site.getChannelIndexes();
        mChannels.clear();

        for(int x = 0; x < channels.size(); x++)
        {
            mChannels.put(indexes.get(x), channels.get(x));
        }

        mChannelIndex = indexes.isEmpty() ? 0 : indexes.getFirst();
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

    private void process(CallHeader header, long timestamp)
    {
        if(header.hasUnit())
        {
            mUnits.put(header.formattedUnitId(), header.alias());
        }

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

    private void process(VoicePacket voice, Header slotHeader, long timestamp)
    {
        VoicePacket first = null;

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
            mCall.mDetector.add(first, null);
        }

        mUnconfirmed = null;
        mCall.mDetector.add(voice, slotHeader);
        mCall.mEncrypted |= voice.isEncrypted();
        mCall.mSceneOfIncident = voice.isSceneOfIncident();
        mCall.mHeaderLast = false;

        //The slot header can be for the other timeslot's call
        if(slotHeader.isForCall(voice.getCallNumber()))
        {
            mCall.mEmergency |= slotHeader.isEmergency();

            //Identifies the group when the call header wasn't received
            if(mCall.mGroup == 0)
            {
                setGroup(slotHeader.getGroup());
            }
        }

        update(timestamp);
    }

    /** Starts a call, and ends the timeslot's current call. */
    private void start(long timestamp, int number, CallHeader header)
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
    private void setHeader(CallHeader header)
    {
        mCall.mHeader = header;
        header.identifiers().stream().filter(identifier -> identifier.getRole() != Role.TO)
            .forEach(getIdentifierCollection()::update);
        setGroup(header.group());
    }

    /**
     * Sets the called group.  A talkgroup set is identified as a patch group with its talkgroups, so that the call has
     * the aliases of those talkgroups.
     */
    private void setGroup(int group)
    {
        mCall.mGroup = group;
        TalkgroupSetBroadcast set = mTalkgroupSets.get(group);

        if(set == null)
        {
            getIdentifierCollection().update(new OpenSkyTalkgroupIdentifier(group));
            getIdentifierCollection().remove(IdentifierClass.USER, Form.PATCH_GROUP, Role.TO);
        }
        else
        {
            getIdentifierCollection().update(OpenSkyPatchGroup.create(set));
            getIdentifierCollection().remove(IdentifierClass.USER, Form.TALKGROUP, Role.TO);
        }
    }

    private void update(long timestamp)
    {
        DecodeEvent event = mCall.mEvent;
        CallHeader header = mCall.mHeader;
        mCall.mLast = timestamp;
        event.setIdentifierCollection(getIdentifierCollection().copyOf());
        event.setDecodeEventType(getCallType());
        event.setDetails((mCall.mEmergency ? "EMERGENCY " : "") + (mCall.mEncrypted ? "ENCRYPTED " : "") +
            (mCall.mNumber == 0 ? "NO VOICE" : mCall.mSceneOfIncident ? "SOI" : "CALL NUMBER:" + mCall.mNumber) +
            (header == null || header.alias().isEmpty() ? "" : " UNIT:" + header.alias()) +
            (mCall.mDetector.getVocoder() == VocoderDetector.Vocoder.OLDER ? " NO AUDIO - OLDER VOCODER" : ""));
        event.update(timestamp);
        broadcast(event);
        //Opens the audio squelch, unless the call is encrypted
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.CONTINUATION,
            mCall.mEncrypted ? State.ENCRYPTED : State.CALL, getTimeslot()));
    }

    /** Event type for the current call */
    private DecodeEventType getCallType()
    {
        if(mCall.mGroup == 0)
        {
            return mCall.mEncrypted ? DecodeEventType.CALL_ENCRYPTED : DecodeEventType.CALL;
        }

        if(getIdentifierCollection().getToIdentifier() instanceof PatchGroupIdentifier)
        {
            return mCall.mEncrypted ? DecodeEventType.CALL_PATCH_GROUP_ENCRYPTED : DecodeEventType.CALL_PATCH_GROUP;
        }

        return mCall.mEncrypted ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP;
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
            sb.append("OpenSky\nMode ").append(mSceneOfIncident ? "SOI (scene of incident)" : "network")
                .append("\nSlot syncs ").append(mSyncs).append("\nSlot messages ").append(mSlots)
                .append("\nSlots without a sync ").append(mPredicted).append("\nData registrations ").append(mRegistrations)
                .append("\nCallsign ").append(mCallsign.isEmpty() ? "not received" : mCallsign)
                .append("\nSites");
            mSites.forEach((id, site) -> sb.append("\n  ").append(id).append(' ').append(site));
            sb.append("\nTalkgroup sets");
            mTalkgroupSets.forEach((group, set) -> sb.append("\n  ").append(group).append(' ').append(set.getTalkgroups()));
            sb.append("\nLast calls on other channels");
            mOtherCalls.forEach((index, call) -> sb.append("\n  CHANNEL ").append(mChannels.get(index)).append(' ')
                .append(call));
            sb.append('\n');
        }

        sb.append("Timeslot ").append(getTimeslot()).append("\nCalls ").append(mCallCount).append("\nUnits");
        mUnits.forEach((id, alias) -> sb.append("\n  ").append(id).append(' ').append(alias));
        return sb.append('\n').toString();
    }
}
