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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.channel.state.ChangeChannelTimeoutEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.TimeslotDecoderState;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.tetra.identifier.TetraIpAddress;
import io.github.dsheirer.module.decode.tetra.identifier.TetraPseudoRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import io.github.dsheirer.module.decode.tetra.message.cmce.DCallProceeding;
import io.github.dsheirer.module.decode.tetra.message.cmce.DCallRestore;
import io.github.dsheirer.module.decode.tetra.message.cmce.DConnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.DConnectAcknowledge;
import io.github.dsheirer.module.decode.tetra.message.cmce.DDisconnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.DRelease;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSdsData;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSetup;
import io.github.dsheirer.module.decode.tetra.message.cmce.DStatus;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxCeased;
import io.github.dsheirer.module.decode.tetra.message.cmce.TransmissionControlMessage;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmConnectAcknowledge;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmMessage;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressType;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressing;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmInfo;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmOccupied;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmRelease;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmSetup;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmSetupPresence;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmShortDataMessage;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmTxCeased;
import io.github.dsheirer.module.decode.tetra.message.llc.LlcMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssign;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssignFrame18;
import io.github.dsheirer.module.decode.tetra.message.mac.ChannelAllocation;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEnd;
import io.github.dsheirer.module.decode.tetra.message.mac.MacMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.MacResource;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcast;
import io.github.dsheirer.module.decode.tetra.message.mm.DAttachDetachGroupIdentity;
import io.github.dsheirer.module.decode.tetra.message.mm.DAttachDetachGroupIdentityAcknowledgement;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateAccept;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateReject;
import io.github.dsheirer.module.decode.tetra.message.mm.GroupIdentity;
import io.github.dsheirer.module.decode.tetra.message.sds.ConcatenatedSdsPart;
import io.github.dsheirer.module.decode.tetra.message.sds.ISdsLocation;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsConcatenatedMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipLocationReport;
import io.github.dsheirer.module.decode.tetra.message.sndcp.Ipv4Packet;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnData;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnUnitData;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decoder state for one of the four TETRA timeslots.  The four instances of a channel share the network state.  Call
 * and data signalling is processed by the timeslot that it is received on and the traffic state of a timeslot follows
 * the access assignment and traffic messages.  The call state of a timeslot controls the audio squelch for the
 * timeslot's TETRA audio module.
 *
 * A channel allocation to a timeslot of another carrier of the cell is passed to the traffic channel manager, which
 * starts a traffic channel to follow the carrier.  The traffic channel's decoder states share the network state of the
 * control channel, so they identify the call on each timeslot from its traffic usage marker, and they report the call
 * events through the traffic channel manager.
 */
public class TetraDecoderState extends TimeslotDecoderState
{
    //A repeated event (ie call setup retransmissions) within this period is not reported again
    private static final long DUPLICATE_EVENT_MILLIS = 10_000;
    //A call ends when there is no traffic or call signalling for this period
    private static final long CALL_IDLE_MILLIS = 2_000;
    //Traffic must still be present this long (about one TDMA frame) after the access assignment announced it
    private static final long CONFIRMATION_MINIMUM_MILLIS = 40;
    private static final int MAX_RECENT_EVENTS = 200;
    //A traffic channel timeslot fades after this period without traffic.  Calls can stay on the traffic channel during
    //the call hang time between transmissions, and a traffic channel ends sooner when the call is released.
    private static final long TRAFFIC_CHANNEL_FADE_MILLIS = 5_000;

    private final Channel mChannel;
    private final TetraNetworkState mNetworkState;
    private final TetraTrafficChannelManager mTrafficChannelManager;
    private final Map<String,Long> mRecentEvents = new HashMap<>();
    private DecodeEvent mCurrentCallEvent;
    private TetraCall mCurrentCall;
    private long mLastCallActivity;
    //Traffic usage marker awaiting confirmation by a second access assignment
    private int mPendingUsageMarker = -1;
    private long mPendingUsageMarkerTimestamp;
    //Channel allocation awaiting the call control PDU that follows it in the same MAC PDU
    private PendingAllocation mPendingAllocation;
    //MAC-END whose channel allocation awaits the LLC PDU of the TM-SDU that it ends
    private MacEnd mPendingEnd;
    //Call that last used this timeslot
    private TetraCall mLastCall;
    //Carrier of a traffic channel
    private TetraChannel mCarrier;
    //Downlink usage marker of this timeslot from the last ACCESS-ASSIGN for frames 1-17, or -1 when not yet known
    private int mDownlinkUsage = -1;
    //Change away from common control that awaits confirmation by a later frame, or -1 when none, and its frame number
    private int mPendingDownlinkUsage = -1;
    private int mPendingDownlinkUsageFrame;
    //State that this decoder state last reported, or null
    private State mReportedState;

    /**
     * Constructs an instance without traffic channel following
     * @param timeslot 1-4
     * @param networkState shared by the timeslots of the channel
     */
    public TetraDecoderState(int timeslot, TetraNetworkState networkState)
    {
        this(null, timeslot, networkState, null);
    }

    /**
     * Constructs an instance
     * @param channel configuration, or null
     * @param timeslot 1-4
     * @param networkState shared by the timeslots of the channel and, for a trunked site, its traffic channels
     * @param trafficChannelManager to follow calls onto other carriers, or null
     */
    public TetraDecoderState(Channel channel, int timeslot, TetraNetworkState networkState,
                             TetraTrafficChannelManager trafficChannelManager)
    {
        super(timeslot);
        mChannel = channel;
        mNetworkState = networkState;
        mTrafficChannelManager = trafficChannelManager;
    }

    /**
     * Indicates if this is a traffic channel that follows a carrier for the control channel
     */
    private boolean isTrafficChannel()
    {
        return mChannel != null && mChannel.isTrafficChannel() && mTrafficChannelManager != null;
    }

    /**
     * Carrier that this channel decodes, or null when it isn't known
     */
    private TetraChannel getCarrier()
    {
        if(mCarrier != null)
        {
            return mCarrier;
        }

        return getCurrentFrequency() > 0 ? new TetraChannel(-1, getCurrentFrequency()) : null;
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRA;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof SyncLossMessage)
        {
            endCall(message.getTimestamp());
            return;
        }

        if(mPendingEnd != null && message instanceof TetraMessage next && next.getTimeslot() == getTimeslot())
        {
            processEndAllocation(next);
        }

        if(!(message instanceof TetraMessage tetra) || !tetra.isValid() || tetra.getTimeslot() != getTimeslot())
        {
            return;
        }

        if(mCurrentCallEvent != null && tetra.getTimestamp() - mLastCallActivity > CALL_IDLE_MILLIS)
        {
            endCall(mLastCallActivity);
        }

        //A MAC PDU's layer 3 PDU is dispatched right after it, so a channel allocation that wasn't claimed by a call
        //control PDU before the next MAC PDU was sent without one (or encrypted), and it's processed for the usage marker
        if(tetra instanceof MacMessage && mPendingAllocation != null)
        {
            PendingAllocation pending = mPendingAllocation;
            mPendingAllocation = null;
            allocate(pending, pending.call(), "CHANNEL ALLOCATION");
        }

        if(tetra instanceof MacTraffic traffic)
        {
            processTraffic(traffic);
        }
        else if(tetra instanceof AccessAssign assign)
        {
            processAccessAssign(assign);
        }
        else
        {
            processSignalling(tetra);
        }

        confirmDownlinkUsage(tetra);

        //Access assignments are only dispatched when they change, so every message on the timeslot refreshes its role
        refreshSlotState(tetra);
    }

    /**
     * State for the role of this timeslot that the downlink usage marker of its ACCESS-ASSIGN describes: CONTROL for
     * common and/or assigned control, ACTIVE for unallocated, otherwise null (traffic, which the call reports, or not
     * yet known).  A traffic channel can't be a control channel, and the control state would keep it from fading, so
     * its timeslots are ACTIVE.
     */
    private State getSlotState()
    {
        if(isTrafficChannel())
        {
            return State.ACTIVE;
        }

        return switch(mDownlinkUsage)
        {
            case AccessAssign.USAGE_UNALLOCATED -> State.ACTIVE;
            case AccessAssign.USAGE_ASSIGNED_CONTROL, AccessAssign.USAGE_COMMON_CONTROL,
                 AccessAssign.USAGE_COMMON_AND_ASSIGNED_CONTROL -> State.CONTROL;
            default -> null;
        };
    }

    /**
     * Applies a pending change away from common control once a message from a later frame shows that the access
     * assignment wasn't changed back.  The access assignment is dispatched only when it changes, and before the other
     * messages of its burst except a MAC-SYNC, so a later frame's message other than a MAC-SYNC confirms it.  Frame 18
     * has no access assignment for the downlink usage, so its messages don't confirm it.
     */
    private void confirmDownlinkUsage(TetraMessage message)
    {
        int frame = message.getContext().frame();

        if(mPendingDownlinkUsage >= 0 && !(message instanceof MacSync) && !(message instanceof AccessAssign) &&
            !(message instanceof AccessAssignFrame18) && frame != 18 && frame != mPendingDownlinkUsageFrame)
        {
            mDownlinkUsage = mPendingDownlinkUsage;
            mPendingDownlinkUsage = -1;
        }
    }

    /**
     * Broadcasts a decoder state event.  The channel state won't change from CONTROL or ENCRYPTED to most other states
     * (only to IDLE, FADE, ...), which keeps stray messages from changing a control channel or an encrypted call's
     * state.  The role of a TETRA timeslot comes from its access assignments and calls, so when the role changes, the
     * state changes to IDLE and then to the new state.
     */
    private void report(Event event, State state)
    {
        if(mReportedState != null && mReportedState != state && !mReportedState.canChangeTo(state) &&
            mReportedState.canChangeTo(State.IDLE))
        {
            broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.IDLE, getTimeslot()));
        }

        mReportedState = state;
        broadcast(new DecoderStateEvent(this, event, state, getTimeslot()));
    }

    /**
     * State of this timeslot when it isn't carrying a call: its role, or ACTIVE when the role isn't known
     */
    private State getIdleState()
    {
        State state = getSlotState();
        return state != null ? state : State.ACTIVE;
    }

    /**
     * Reports the role of this timeslot while it isn't carrying a call.  Until an ACCESS-ASSIGN identifies the role,
     * MAC-SYNC and MAC-SYSINFO broadcast signalling indicate a control channel.
     */
    private void refreshSlotState(TetraMessage message)
    {
        if(isTrafficChannel() || mCurrentCallEvent != null)
        {
            return;
        }

        State state = getSlotState();

        if(state == null && mDownlinkUsage < 0 && (message instanceof MacSync || message instanceof MacSysinfo))
        {
            state = State.CONTROL;
        }

        if(state != null)
        {
            report(Event.DECODE, state);
        }
    }

    private void processSignalling(TetraMessage message)
    {
        switch(message)
        {
            case MacSync sync -> mNetworkState.update(sync);
            case MacSysinfo sysinfo -> mNetworkState.update(sysinfo);
            case DNetworkBroadcast broadcast -> mNetworkState.update(broadcast);
            case MacResource resource ->
            {
                if(resource.getAddress().hasSsi())
                {
                    processAllocation(resource, resource.getAddress().ssi(), resource.getAddress().usageMarker(),
                        resource.getChannelAllocation());
                }
            }
            case MacEnd end ->
            {
                //The MAC-END carries the address of the MAC-RESOURCE that started the fragmented TM-SDU
                if(end.getChannelAllocation() != null && end.getContext().address().hasSsi())
                {
                    mPendingEnd = end;
                }
            }
            case DSetup setup -> processSetup(setup);
            case DConnect connect -> processCallControl(connect, connect.getCallIdentifier(), "CONNECT");
            case DConnectAcknowledge acknowledge ->
                processCallControl(acknowledge, acknowledge.getCallIdentifier(), "CONNECT ACKNOWLEDGE");
            case DCallRestore restore -> processCallControl(restore, restore.getCallIdentifier(), "CALL RESTORE");
            case DCallProceeding proceeding ->
                processCallControl(proceeding, proceeding.getCallIdentifier(), "PROCEEDING");
            case TransmissionControlMessage transmission -> processTransmission(transmission);
            case DTxCeased ceased ->
            {
                TetraCall call = mNetworkState.getCall(ceased.getCallIdentifier(), ceased.getTimestamp());
                call.setSource(0);

                if(mCurrentCall == call)
                {
                    endCall(ceased.getTimestamp());
                }
            }
            case DRelease release -> processRelease(release, release.getCallIdentifier(),
                release.getDisconnectCause().toString());
            case DDisconnect disconnect -> processRelease(disconnect, disconnect.getCallIdentifier(),
                disconnect.getDisconnectCause().toString());
            case DStatus status -> processStatus(status);
            case SdsConcatenatedMessage concatenated -> processShortData(concatenated, concatenated.getSource(),
                concatenated.getDestination(), concatenated.getSdsMessage());
            case DSdsData data -> processShortData(data, data.getCallingRadio() != null ?
                data.getCallingRadio().getValue() : 0, data.getContext().address().ssi(), data.getSdsMessage());
            case DLocationUpdateAccept accept ->
                event(accept, DecodeEventType.REGISTER, 0, accept.getContext().address().ssi(),
                    "LOCATION UPDATE ACCEPT " + accept.getLocationUpdateAcceptType() +
                        groups(accept.getGroupIdentities()));
            case DLocationUpdateReject reject ->
                event(reject, DecodeEventType.RESPONSE, 0, reject.getContext().address().ssi(),
                    "LOCATION UPDATE REJECT " + reject.getRejectCause());
            case DAttachDetachGroupIdentity attach ->
            {
                attach.getGroupIdentities().forEach(group -> mNetworkState.addGroup(group.gssi()));
                event(attach, DecodeEventType.AFFILIATE, 0, attach.getContext().address().ssi(),
                    "GROUP ATTACH/DETACH" + groups(attach.getGroupIdentities()));
            }
            case DAttachDetachGroupIdentityAcknowledgement acknowledgement ->
            {
                acknowledgement.getGroupIdentities().forEach(group -> mNetworkState.addGroup(group.gssi()));
                event(acknowledgement, DecodeEventType.AFFILIATE, 0, acknowledgement.getContext().address().ssi(),
                    (acknowledgement.isRejected() ? "GROUP ATTACH REJECTED" : "GROUP ATTACH ACCEPTED") +
                        groups(acknowledgement.getGroupIdentities()));
            }
            case SnData data -> processPacket(data, data.getIpv4Packet(), data.getLipReport());
            case SnUnitData data -> processPacket(data, data.getIpv4Packet(), data.getLipReport());
            case DmMessage dm -> processDirectMode(dm);
            default ->
            {
            }
        }
    }

    private static String groups(List<GroupIdentity> groups)
    {
        StringBuilder sb = new StringBuilder();
        groups.forEach(group -> sb.append(' ').append(group));
        return sb.toString();
    }

    /**
     * Processes the channel allocation of the MAC-END that preceded the message.  The allocation belongs to the
     * TM-SDU that the MAC-END ends, whose LLC PDU is dispatched right after it.  It's dropped when that LLC PDU fails
     * its frame check sequence: the TM-SDU is corrupt, or was joined from the fragments of two TM-SDUs.
     * @param next message on this timeslot after the MAC-END
     */
    private void processEndAllocation(TetraMessage next)
    {
        MacEnd end = mPendingEnd;
        mPendingEnd = null;

        if(next instanceof LlcMessage llc && !llc.isValid())
        {
            return;
        }

        processAllocation(end, end.getContext().address().ssi(), end.getContext().address().usageMarker(),
            end.getChannelAllocation());
    }

    /**
     * Records the usage marker assignment and reports a channel assignment
     */
    private void processAllocation(TetraMessage message, int ssi, int usageMarker, ChannelAllocation allocation)
    {
        if(ssi <= 0)
        {
            return;
        }

        TetraCall call = null;

        if(usageMarker >= 0)
        {
            call = mNetworkState.getCallForUsageMarker(usageMarker);

            if(call == null || call.getDestination() != ssi)
            {
                call = new TetraCall(message.getTimestamp());
                call.setDestination(ssi);
                call.setGroup(mNetworkState.isKnownGroup(ssi));
                mNetworkState.setUsageMarker(usageMarker, call);
            }

            //Air interface encryption also encrypts the traffic.  The traffic slot has no MAC header to indicate this,
            //so it's learned from the encrypted MAC PDUs that are addressed with the call's usage marker.
            if(message.getContext().isEncrypted())
            {
                call.setEncrypted(true);
            }

            call.touch(message.getTimestamp());
        }

        if(allocation != null && allocation.getTimeslotBitmap() != 0)
        {
            if(isFollowed(allocation))
            {
                //The call control PDU that follows identifies the call.  The traffic channel manager reports the call.
                if(call == null)
                {
                    call = new TetraCall(message.getTimestamp());
                    call.setDestination(ssi);
                    call.setGroup(mNetworkState.isKnownGroup(ssi));
                }

                mPendingAllocation = new PendingAllocation(message, allocation, call);
            }
            else
            {
                event(message, DecodeEventType.NOTIFICATION, 0, ssi, allocation.toString());
            }
        }
    }

    /**
     * Indicates if the traffic channel manager follows the channel allocation: an allocation of a downlink timeslot on
     * another carrier of this cell, whose frequency is known.  The control channel follows the timeslots of the main
     * carrier itself.  A traffic channel passes the allocations of its own carrier to the traffic channel manager too,
     * since it reports its calls through the traffic channel manager.
     */
    private boolean isFollowed(ChannelAllocation allocation)
    {
        if(mTrafficChannelManager == null || allocation.isCellChange() || allocation.getUpDownlinkAssigned() == 2)
        {
            return false;
        }

        if(allocation.getCarrierNumber() == mNetworkState.getMainCarrier())
        {
            return false;
        }

        TetraChannel channel = mNetworkState.getChannel(allocation);
        return channel.isValid() && (isTrafficChannel() || channel.getDownlinkFrequency() != getCurrentFrequency());
    }

    /**
     * Claims the pending channel allocation for the call that the call control PDU after it identifies
     * @param call identified by the call control PDU
     * @param details for the call event
     * @return true if there was a pending channel allocation
     */
    private boolean claimAllocation(TetraCall call, String details)
    {
        if(mPendingAllocation == null)
        {
            return false;
        }

        PendingAllocation pending = mPendingAllocation;
        mPendingAllocation = null;
        allocate(pending, call, details);
        return true;
    }

    /**
     * Passes the channel allocation of the call to the traffic channel manager
     */
    private void allocate(PendingAllocation pending, TetraCall call, String details)
    {
        ChannelAllocation allocation = pending.allocation();
        TetraChannel channel = mNetworkState.getChannel(allocation);
        int timeslot = 1;

        while(timeslot < 4 && !allocation.hasTimeslot(timeslot))
        {
            timeslot++;
        }

        call.setTrafficChannel(channel, timeslot);
        call.touch(pending.message().getTimestamp());
        mTrafficChannelManager.processChannelGrant(channel, timeslot, call, getCallIdentifiers(call), details,
            pending.message().getTimestamp());
    }

    private void processSetup(DSetup setup)
    {
        int destination = setup.getContext().address().ssi();
        TetraCall call = mNetworkState.getCall(setup.getCallIdentifier(), setup.getTimestamp());
        boolean group = setup.getBasicServiceInformation().isGroupCall();
        boolean encrypted = setup.getBasicServiceInformation().isEndToEndEncrypted() ||
            setup.getContext().isEncrypted();
        call.setGroup(group);
        call.setSpeech(setup.getBasicServiceInformation().isSpeech());
        call.setEncrypted(encrypted);
        call.setDestination(destination);
        call.setSource(Math.max(setup.getCallingPartySsi(), 0));

        if(setup.getContext().address().usageMarker() >= 0)
        {
            mNetworkState.setUsageMarker(setup.getContext().address().usageMarker(), call);
        }

        if(group)
        {
            mNetworkState.addGroup(destination);
        }
        else
        {
            mNetworkState.addRadio(destination);
        }

        mNetworkState.addRadio(call.getSource());
        DecodeEventType type;

        if(!setup.getBasicServiceInformation().isSpeech())
        {
            type = encrypted ? DecodeEventType.DATA_CALL_ENCRYPTED : DecodeEventType.DATA_CALL;
        }
        else if(group)
        {
            type = encrypted ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP;
        }
        else
        {
            type = encrypted ? DecodeEventType.CALL_UNIT_TO_UNIT_ENCRYPTED : DecodeEventType.CALL_UNIT_TO_UNIT;
        }

        String details = "CALL:" + setup.getCallIdentifier() + " PRIORITY:" + setup.getCallPriority() + " " +
            setup.getBasicServiceInformation();

        //The traffic channel manager reports calls on other carriers, and the calls of a traffic channel
        if(!claimAllocation(call, details) && !isTrafficChannel())
        {
            event(setup, type, call.getSource(), destination, details, group);
        }
    }

    private void processCallControl(TetraMessage message, int callIdentifier, String detail)
    {
        TetraCall call = mNetworkState.getCall(callIdentifier, message.getTimestamp());

        if(call.getDestination() == 0)
        {
            call.setDestination(message.getContext().address().ssi());
            call.setGroup(false);
        }

        if(message.getContext().address().usageMarker() >= 0)
        {
            mNetworkState.setUsageMarker(message.getContext().address().usageMarker(), call);
        }

        claimAllocation(call, "CALL:" + callIdentifier + " " + detail);
    }

    private void processTransmission(TransmissionControlMessage transmission)
    {
        TetraCall call = mNetworkState.getCall(transmission.getCallIdentifier(), transmission.getTimestamp());

        if(call.getDestination() == 0)
        {
            call.setDestination(transmission.getContext().address().ssi());
        }

        if(transmission.getTransmittingRadio() != null)
        {
            call.setSource(transmission.getTransmittingRadio().getValue());
            mNetworkState.addRadio(call.getSource());
        }

        call.setEncrypted(call.isEncrypted() || transmission.isEndToEndEncrypted());

        if(transmission.getContext().address().usageMarker() >= 0)
        {
            mNetworkState.setUsageMarker(transmission.getContext().address().usageMarker(), call);
        }

        claimAllocation(call, "CALL:" + transmission.getCallIdentifier() + " " + transmission.getTransmissionGrant());

        //Signalling received on the traffic timeslot identifies the call that is in progress
        if(mCurrentCallEvent != null)
        {
            applyCall(call);
        }
    }

    private void processRelease(TetraMessage message, int callIdentifier, String cause)
    {
        TetraCall call = mNetworkState.getCall(callIdentifier, message.getTimestamp());
        int destination = call.getDestination() > 0 ? call.getDestination() : message.getContext().address().ssi();
        event(message, DecodeEventType.CALL_END, call.getSource(), destination,
            "CALL:" + callIdentifier + " " + cause, call.isGroup());

        if(mCurrentCall == call)
        {
            endCall(message.getTimestamp());
        }

        if(mTrafficChannelManager != null)
        {
            mTrafficChannelManager.processRelease(call, message.getTimestamp());
        }

        //The call has left this traffic channel timeslot
        if(isTrafficChannel() && (mLastCall == call || (call.getTrafficTimeslot() == getTimeslot() &&
            call.getTrafficChannel() != null && getCarrier() != null &&
            call.getTrafficChannel().getDownlinkFrequency() == getCarrier().getDownlinkFrequency())))
        {
            mLastCall = null;
            report(Event.END, State.TEARDOWN);
        }

        mNetworkState.removeCall(callIdentifier);
    }

    private void processStatus(DStatus status)
    {
        int source = status.hasCallingPartySsi() ? status.getCallingPartySsiValue() : 0;
        DecodeEventType type = status.getPreCodedStatus().isEmergency() ? DecodeEventType.EMERGENCY :
            DecodeEventType.STATUS;
        event(status, type, source, status.getContext().address().ssi(), status.getPreCodedStatus().toString());
    }

    /**
     * Packet data: a LIP location report in a UDP datagram is reported for the terminal it identifies, otherwise for
     * the sending IP address
     */
    private void processPacket(TetraMessage message, Ipv4Packet packet, LipLocationReport report)
    {
        int destination = message.getContext().address().ssi();

        if(report != null)
        {
            event(message, DecodeEventType.GPS, report.getTerminalSsi(), destination, report.getLocationSummary() +
                " " + packet.summary(), false, report.hasPosition() ? report : null,
                report.getTerminalSsi() > 0 ? null : TetraIpAddress.createFrom(packet.source()));
            return;
        }

        event(message, DecodeEventType.DATA_PACKET, 0, destination, packet != null ? packet.summary() : "PACKET DATA");
    }

    private void processShortData(TetraMessage message, int source, int destination, SdsMessage sds)
    {
        //A concatenation part is reported with its reassembled message
        if(sds instanceof ConcatenatedSdsPart part && part.isConcatenationPart())
        {
            return;
        }

        if(sds instanceof ISdsLocation location)
        {
            //A report forwarded for another terminal identifies it, otherwise the report is about the sender
            int terminal = location.getTerminalSsi() > 0 ? location.getTerminalSsi() : source;
            event(message, DecodeEventType.GPS, terminal, destination, location.getLocationSummary(),
                mNetworkState.isKnownGroup(destination), location.hasPosition() ? location : null);
            return;
        }

        String text = sds.getText();
        DecodeEventType type = text != null ? DecodeEventType.TEXT_MESSAGE : DecodeEventType.SDM;
        event(message, type, source, destination, text != null ? text : sds.getDescription());
    }

    private void processDirectMode(DmMessage message)
    {
        int source = message.getAddressing().source();
        int destination = message.getAddressing().destination();

        switch(message)
        {
            case DmSetup setup -> directCall(setup);
            case DmSetupPresence setup -> directCall(setup);
            case DmOccupied occupied -> directCall(occupied);
            case DmConnectAcknowledge acknowledge -> directCall(acknowledge);
            case DmTxCeased ceased -> endCall(ceased.getTimestamp());
            case DmRelease release -> endCall(release.getTimestamp());
            case DmInfo info -> directCallingParty(info);
            case DmShortDataMessage data ->
            {
                if(data.getSdsMessage() != null)
                {
                    processShortData(data, source, destination, data.getSdsMessage());
                }
                else if(data.getPreCodedStatus() != null)
                {
                    event(data, DecodeEventType.STATUS, source, destination, data.getPreCodedStatus().toString());
                }
            }
            default ->
            {
            }
        }
    }

    private void directCall(DmMessage message)
    {
        TetraCall call = mCurrentCall;
        int source = message.getAddressing().source();
        int destination = message.getAddressing().destination();

        if(call == null || call.getSource() != source || call.getDestination() != destination)
        {
            endCall(message.getTimestamp());
            call = new TetraCall(message.getTimestamp());
            call.setSource(source);
            call.setPseudoSource(message.getAddressing().isPseudoSource());
            call.setDestination(destination);
            call.setGroup(message.isGroupCall());
            call.setEncrypted(message.getAddressing().encryptionState() != 0);

            if(call.isGroup())
            {
                mNetworkState.addGroup(destination);
            }
            else
            {
                mNetworkState.addRadio(destination);
            }

            //A pseudo SSI is a temporary address, not a radio of the network
            if(!call.isPseudoSource())
            {
                mNetworkState.addRadio(source);
            }
        }

        continueCall(call, message.getTimestamp(), directCallDetails(call));
    }

    /**
     * Details of a DMO call event.  The FROM identifier shows a pseudo SSI source address, alone or with the true
     * calling party, so the details only show a true SSI source address that the calling party replaced.
     */
    private static String directCallDetails(TetraCall call)
    {
        return call.hasCallingParty() && !call.isPseudoSource() ? "DIRECT MODE SOURCE SSI:" + call.getSource() :
            "DIRECT MODE";
    }

    /**
     * A DM-INFO during a call carries the caller's true identity (TPNI) when the call's source address isn't the
     * caller's own ISSI (EN 300 396-3 clause 6.2.4.3).  It becomes the call's FROM identifier, and the event details
     * keep the source address that the call was set up with.
     */
    private void directCallingParty(DmInfo info)
    {
        TetraCall call = mCurrentCall;
        int ssi = info.getCallingPartySsi();

        if(ssi <= 0 || call == null || mCurrentCallEvent == null ||
            call.getDestination() != info.getAddressing().destination())
        {
            return;
        }

        int mcc = info.getCallingPartyMcc();
        int mnc = info.getCallingPartyMnc();

        if(!call.isCallingParty(ssi, mcc, mnc))
        {
            call.setCallingParty(ssi, mcc, mnc);
            mCurrentCallEvent.setDetails(directCallDetails(call));
            applyCall(call);
        }
    }

    /**
     * A traffic usage marker in the access assignment identifies the call on this timeslot
     */
    private void processAccessAssign(AccessAssign assign)
    {
        int usage = assign.getDownlinkUsageMarker();

        //A control channel timeslot rarely changes its role, so an access assignment that takes it away from common
        //control waits for confirmation, so that a single access assignment reception error doesn't change the state
        if(mDownlinkUsage == AccessAssign.USAGE_COMMON_CONTROL && usage != AccessAssign.USAGE_COMMON_CONTROL)
        {
            mPendingDownlinkUsage = usage;
            mPendingDownlinkUsageFrame = assign.getContext().frame();
        }
        else
        {
            mDownlinkUsage = usage;
            mPendingDownlinkUsage = -1;
        }

        if(assign.isDownlinkTraffic())
        {
            //Start a call only when two access assignments agree, so that a reception error doesn't create a call.
            //Access assignments are only reported when they change, so traffic data also confirms the marker.
            if(mCurrentCallEvent == null)
            {
                mPendingUsageMarker = assign.getDownlinkUsageMarker();
                mPendingUsageMarkerTimestamp = assign.getTimestamp();
                return;
            }

            TetraCall call = mNetworkState.getCallForUsageMarker(assign.getDownlinkUsageMarker());

            if(call == null)
            {
                call = new TetraCall(assign.getTimestamp());
                mNetworkState.setUsageMarker(assign.getDownlinkUsageMarker(), call);
            }

            continueCall(call, assign.getTimestamp(), "USAGE MARKER " + assign.getDownlinkUsageMarker());
        }
        else
        {
            mPendingUsageMarker = -1;
            endCall(assign.getTimestamp());
        }
    }

    /**
     * Traffic starts the call that was announced by the usage marker, once the traffic continues for a second frame,
     * and continues the current call
     */
    private void processTraffic(MacTraffic traffic)
    {
        if(mCurrentCall != null)
        {
            continueCall(mCurrentCall, traffic.getTimestamp(), null);
            return;
        }

        long elapsed = traffic.getTimestamp() - mPendingUsageMarkerTimestamp;

        if(mPendingUsageMarker >= 0 && elapsed >= CONFIRMATION_MINIMUM_MILLIS && elapsed < CALL_IDLE_MILLIS)
        {
            TetraCall call = mNetworkState.getCallForUsageMarker(mPendingUsageMarker);

            if(call == null)
            {
                call = new TetraCall(traffic.getTimestamp());
                mNetworkState.setUsageMarker(mPendingUsageMarker, call);
            }

            continueCall(call, traffic.getTimestamp(), "USAGE MARKER " + mPendingUsageMarker);
            mPendingUsageMarker = -1;
        }
    }

    /**
     * Starts or continues the call on this timeslot
     */
    private void continueCall(TetraCall call, long timestamp, String details)
    {
        mLastCallActivity = timestamp;
        call.touch(timestamp);
        boolean started = mCurrentCallEvent == null || mCurrentCall != call;

        if(started)
        {
            if(mCurrentCallEvent != null)
            {
                endCall(timestamp);
            }

            mCurrentCall = call;
            mLastCall = call;
            updateIdentifiers(call);
            mCurrentCallEvent = DecodeEvent.builder(call.getDecodeEventType(), timestamp)
                .protocol(Protocol.TETRA)
                .timeslot(getTimeslot())
                .channel(getCurrentChannel())
                .identifiers(new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers(), getTimeslot()))
                .details(details != null ? details : "TRAFFIC")
                .build();
        }
        else
        {
            mCurrentCallEvent.update(timestamp);
        }

        broadcastCallEvent(timestamp);
        //The channel state opens the audio squelch only for the CALL state, so encrypted and data calls aren't decoded
        //to audio
        State state = call.isEncrypted() ? State.ENCRYPTED : (call.isSpeech() ? State.CALL : State.DATA);
        report(started ? Event.START : Event.CONTINUATION, state);
    }

    /**
     * Updates the current call with identifiers learned during the call
     */
    private void applyCall(TetraCall call)
    {
        mCurrentCall = call;
        updateIdentifiers(call);
        mCurrentCallEvent.setIdentifierCollection(new MutableIdentifierCollection(
            getIdentifierCollection().getIdentifiers(), getTimeslot()));
        broadcastCallEvent(mLastCallActivity);
    }

    /**
     * Broadcasts the current call event.  A traffic channel reports its calls through the traffic channel manager,
     * which tracks the call event that the control channel's channel allocation created.
     */
    private void broadcastCallEvent(long timestamp)
    {
        if(isTrafficChannel())
        {
            mTrafficChannelManager.processTrafficCall(getCarrier(), getTimeslot(), mCurrentCall,
                new ArrayList<>(getIdentifierCollection().getIdentifiers(IdentifierClass.USER)), timestamp);
        }
        else
        {
            broadcast(mCurrentCallEvent);
        }
    }

    /**
     * Identifiers of a call
     */
    private List<Identifier> getCallIdentifiers(TetraCall call)
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(call.getDestination() > 0)
        {
            identifiers.add(call.isGroup() ? talkgroup(call.getDestination()) : radio(call.getDestination(), Role.TO));
        }

        if(call.getSource() > 0 || call.hasCallingParty())
        {
            identifiers.add(source(call));
        }

        return identifiers;
    }

    private void updateIdentifiers(TetraCall call)
    {
        getIdentifierCollection().remove(IdentifierClass.USER);

        if(call.getDestination() > 0)
        {
            getIdentifierCollection().update(call.isGroup() ?
                talkgroup(call.getDestination()) :
                radio(call.getDestination(), Role.TO));
        }

        if(call.getSource() > 0 || call.hasCallingParty())
        {
            getIdentifierCollection().update(source(call));
        }
    }

    /**
     * FROM identifier of a call: the true calling party from a DMO DM-INFO when known, otherwise the source address
     */
    private TetraRadioIdentifier source(TetraCall call)
    {
        if(call.hasCallingParty())
        {
            //The true identity carries the pseudo SSI that the call was set up with
            return new TetraRadioIdentifier(call.getCallingPartySsi(), call.getCallingPartyMcc(),
                call.getCallingPartyMnc(), Role.FROM, call.isPseudoSource() ? call.getSource() : 0);
        }

        return call.isPseudoSource() ? new TetraPseudoRadioIdentifier(call.getSource(), Role.FROM) :
            radio(call.getSource(), Role.FROM);
    }

    /**
     * Radio identifier for an address of a message: a DMO pseudo SSI address is never aliased
     */
    private TetraRadioIdentifier radio(TetraMessage message, int ssi, Role role)
    {
        if(message instanceof DmMessage dm)
        {
            DmAddressing addressing = dm.getAddressing();

            if(role == Role.FROM && ssi == addressing.source() && addressing.isPseudoSource())
            {
                return new TetraPseudoRadioIdentifier(ssi, role);
            }

            if(role == Role.TO && ssi == addressing.destination() &&
                addressing.destinationType() == DmAddressType.PSEUDO_SSI)
            {
                return new TetraPseudoRadioIdentifier(ssi, role);
            }
        }

        return radio(ssi, role);
    }

    /**
     * Talkgroup identifier qualified with the network of the current cell
     */
    private TetraTalkgroupIdentifier talkgroup(int gssi)
    {
        return new TetraTalkgroupIdentifier(gssi, mNetworkState.getMcc(), mNetworkState.getMnc(), Role.TO);
    }

    /**
     * Radio identifier qualified with the network of the current cell
     */
    private TetraRadioIdentifier radio(int issi, Role role)
    {
        return new TetraRadioIdentifier(issi, mNetworkState.getMcc(), mNetworkState.getMnc(), role);
    }

    private void endCall(long timestamp)
    {
        if(mCurrentCallEvent != null)
        {
            mCurrentCallEvent.end(timestamp);

            if(isTrafficChannel())
            {
                mTrafficChannelManager.processEndCall(getCarrier(), getTimeslot(), timestamp);
            }
            else
            {
                broadcast(mCurrentCallEvent);
            }

            mCurrentCallEvent = null;
            mCurrentCall = null;
            getIdentifierCollection().remove(IdentifierClass.USER);
            report(Event.CONTINUATION, getIdleState());
        }
    }

    private void event(TetraMessage message, DecodeEventType type, int source, int destination, String details)
    {
        event(message, type, source, destination, details, mNetworkState.isKnownGroup(destination));
    }

    /**
     * Reports a decode event, suppressing retransmissions
     */
    private void event(TetraMessage message, DecodeEventType type, int source, int destination, String details,
                       boolean groupDestination)
    {
        event(message, type, source, destination, details, groupDestination, null);
    }

    /**
     * Reports a decode event, suppressing retransmissions.  An event with a location report is plottable on the map.
     */
    private void event(TetraMessage message, DecodeEventType type, int source, int destination, String details,
                       boolean groupDestination, ISdsLocation location)
    {
        event(message, type, source, destination, details, groupDestination, location, null);
    }

    /**
     * Reports a decode event, suppressing retransmissions
     * @param sourceAddress identifies the sender when there's no source SSI (ie an IP address), or null
     */
    private void event(TetraMessage message, DecodeEventType type, int source, int destination, String details,
                       boolean groupDestination, ISdsLocation location, Identifier sourceAddress)
    {
        String key = type + ":" + source + ":" + sourceAddress + ":" + destination + ":" + details;
        Long previous = mRecentEvents.put(key, message.getTimestamp());

        if(mRecentEvents.size() > MAX_RECENT_EVENTS)
        {
            mRecentEvents.values().removeIf(time -> message.getTimestamp() - time > DUPLICATE_EVENT_MILLIS);
        }

        if(previous != null && message.getTimestamp() - previous < DUPLICATE_EVENT_MILLIS)
        {
            return;
        }

        MutableIdentifierCollection identifiers = new MutableIdentifierCollection(getIdentifierCollection()
            .getIdentifiers(), getTimeslot());
        identifiers.remove(IdentifierClass.USER);

        if(destination > 0)
        {
            identifiers.update(groupDestination ? talkgroup(destination) :
                radio(message, destination, Role.TO));
        }

        if(source > 0)
        {
            identifiers.update(radio(message, source, Role.FROM));
        }
        else if(sourceAddress != null)
        {
            identifiers.update(sourceAddress);
        }

        String eventDetails = details + (message.getContext().isEncrypted() ? " ENCRYPTED" : "");

        if(location != null)
        {
            PlottableDecodeEvent.PlottableDecodeEventBuilder builder = PlottableDecodeEvent
                .plottableBuilder(type, message.getTimestamp())
                .protocol(Protocol.TETRA)
                .channel(getCurrentChannel())
                .identifiers(identifiers)
                .details(eventDetails)
                .location(new GeoPosition(location.getLatitude(), location.getLongitude()));

            if(location.getSpeed() != null)
            {
                builder.speed(location.getSpeed());
            }

            if(location.getHeading() != null)
            {
                builder.heading(location.getHeading());
            }

            PlottableDecodeEvent event = builder.build();
            event.setTimeslot(getTimeslot());
            broadcast(event);
        }
        else
        {
            broadcast(DecodeEvent.builder(type, message.getTimestamp())
                .protocol(Protocol.TETRA)
                .timeslot(getTimeslot())
                .channel(getCurrentChannel())
                .identifiers(identifiers)
                .details(eventDetails)
                .build());
        }

        //A call keeps its own state
        if(mCurrentCallEvent == null)
        {
            report(Event.DECODE, getIdleState());
        }
    }

    @Override
    public void reset()
    {
        super.reset();
        resetState();
        mRecentEvents.clear();
        mPendingAllocation = null;
        mPendingEnd = null;
        mLastCall = null;
        mDownlinkUsage = -1;
        mPendingDownlinkUsage = -1;
        mReportedState = null;

        //The control channel owns the network state that it shares with its traffic channels
        if(!isTrafficChannel())
        {
            mNetworkState.reset();
        }
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        mCurrentCallEvent = null;
        mCurrentCall = null;
    }

    @Override
    public String getActivitySummary()
    {
        //The network state is shared, so only timeslot 1 reports it
        return getTimeslot() == 1 ? mNetworkState.getActivitySummary() : "";
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        switch(event.getEvent())
        {
            case REQUEST_RESET -> resetState();
            case NOTIFICATION_SOURCE_FREQUENCY ->
            {
                setCurrentFrequency(event.getFrequency());

                if(mTrafficChannelManager != null && mChannel != null && mChannel.isStandardChannel() &&
                    getTimeslot() == 1)
                {
                    mTrafficChannelManager.setCurrentControlFrequency(event.getFrequency(), mChannel);
                }
            }
            default ->
            {
            }
        }
    }

    @Override
    public void setCurrentChannel(IChannelDescriptor channel)
    {
        super.setCurrentChannel(channel);

        //Reset clears the current channel, but the carrier of a traffic channel doesn't change
        if(channel instanceof TetraChannel tetra)
        {
            mCarrier = tetra;
        }
    }

    @Override
    public void init()
    {
        if(isTrafficChannel())
        {
            broadcast(new ChangeChannelTimeoutEvent(this, Channel.ChannelType.TRAFFIC, TRAFFIC_CHANNEL_FADE_MILLIS,
                getTimeslot()));
        }
    }

    /**
     * Channel allocation of a MAC PDU and the call that its address identifies
     */
    private record PendingAllocation(TetraMessage message, ChannelAllocation allocation, TetraCall call)
    {
    }
}
