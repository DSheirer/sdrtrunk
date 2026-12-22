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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetrapol.channel.TetrapolChannel;
import io.github.dsheirer.module.decode.tetrapol.message.PagingMessage;
import io.github.dsheirer.module.decode.tetrapol.message.RandomAccessAnswer;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.CircuitDataSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.link.TransportFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.CallingAddressTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.CauseTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.ChannelAssignmentTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.DedicatedDataChannelDescription;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.CrisisNotification;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Datagram;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.GroupActivation;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.GroupPaging;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.GroupReject;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.NeighbouringCell;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.RegistrationAck;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.RegistrationNak;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.SystemInfo;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.KeyReference;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Tsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduType;
import io.github.dsheirer.protocol.Protocol;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * TETRAPOL decoder state: tracks the channel state, voice calls on traffic channels, and produces decode events for
 * the control channel signalling.
 */
public class TetrapolDecoderState extends DecoderState
{
    /**
     * A voice call without voice activity for this long is ended.
     */
    private static final long CALL_IDLE_MILLIS = 3000;
    /**
     * A traffic channel is torn down after this long without a call: the base station keeps transmitting idle
     * signalling on an allocated voice channel, so the channel state doesn't fade by itself.
     */
    private static final long TRAFFIC_HANG_MILLIS = 10_000;
    private final Set<String> mSites = new TreeSet<>();
    private final Set<String> mRadiosHeard = new TreeSet<>();
    private final Set<Integer> mTalkgroupsHeard = new TreeSet<>();
    private final Map<Integer,Neighbour> mNeighbours = new TreeMap<>();
    //Dedicated data channels of the cell, from the latest D_DDCH_DESCRIPTION, by channel ID
    private final Map<Integer,DataChannel> mDataChannels = new TreeMap<>();
    private SystemInfo mSystemInfo;
    private DecodeEvent mCurrentCallEvent;
    private TetrapolRadioIdentifier mTalkingParty;
    private ChannelProcessor.ChannelType mChannelType = ChannelProcessor.ChannelType.UNKNOWN;
    private long mLastCallActivity;
    private boolean mCallStarted;

    private final TetrapolTrafficChannelManager mTrafficChannelManager;
    private final boolean mTrafficChannel;
    private long mLastTrafficActivity;
    private boolean mTeardownRequested;
    private boolean mDataChannel;

    /**
     * Constructs an instance for a standard channel that doesn't follow traffic channels (ie the message viewer)
     */
    public TetrapolDecoderState()
    {
        this(null, false);
    }

    /**
     * Constructs an instance
     * @param trafficChannelManager to follow the traffic channels that a control channel assigns, or null
     * @param trafficChannel true for a traffic channel that the traffic channel manager allocated, which is torn down
     * when its call ends
     */
    public TetrapolDecoderState(TetrapolTrafficChannelManager trafficChannelManager, boolean trafficChannel)
    {
        mTrafficChannelManager = trafficChannelManager;
        mTrafficChannel = trafficChannel;
    }

    /**
     * Sets this traffic channel as a dedicated data channel: any valid message keeps the channel, and it is torn down
     * only when it stops decoding.
     */
    public void setDataChannel(boolean dataChannel)
    {
        mDataChannel = dataChannel;
        mChannelType = dataChannel ? ChannelProcessor.ChannelType.DATA : ChannelProcessor.ChannelType.UNKNOWN;
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRAPOL;
    }

    @Override
    public void init()
    {
    }

    /**
     * Processes the message and broadcasts the channel state:
     *
     * - CONTROL: any valid message on a control channel (identified by the system information on the BCH).
     * - CALL: voice frames and the start of speech, and any signalling while a voice call is in progress.
     * - ENCRYPTED: in place of CALL, when the control channel assigned the traffic channel to an encrypted call.
     * - DATA: data service signalling, datagrams, transport layer frames and circuit data signalling (outside a call).
     * - ACTIVE: any other valid messaging, including the channel free and group idle signalling that end a call.
     * - IDLE: no state is broadcast for invalid messages or sync loss, so the channel fades to IDLE when the valid
     *   messaging and sync patterns stop.  A sync loss also ends the current call.
     */
    @Override
    public void receive(IMessage message)
    {
        if(message instanceof SyncLossMessage)
        {
            //A traffic channel isn't torn down on a sync loss, which a fade can cause: without valid messages the
            //channel state fades and tears the traffic channel down
            endCall(message.getTimestamp());
            return;
        }

        if(!(message instanceof TetrapolMessage tetrapol) || !tetrapol.isValid())
        {
            return;
        }

        //A call without voice activity (ie the channel free signalling was missed) is ended
        if(mCurrentCallEvent != null && tetrapol.getTimestamp() - mLastCallActivity > CALL_IDLE_MILLIS)
        {
            endCall(mLastCallActivity);
        }

        State state = switch(tetrapol)
        {
            case VoiceFrame voice ->
            {
                updateCall(voice.getTimestamp(), false);
                yield State.CALL;
            }
            case CircuitDataSignalling cd ->
            {
                if(cd.getTalkingParty() != null)
                {
                    TetrapolRadioIdentifier radio = cd.getTalkingParty();
                    getIdentifierCollection().update(radio);
                    mTalkingParty = radio;
                    mRadiosHeard.add(radio.toString());

                    if(mCurrentCallEvent != null)
                    {
                        updateCall(cd.getTimestamp(), false);
                    }
                }

                yield mCurrentCallEvent != null ? State.CALL : State.DATA;
            }
            case VoiceChannelSignalling vch -> processVoiceChannelSignalling(vch);
            case SystemInfo systemInfo ->
            {
                processSystemInfo(systemInfo);
                yield State.CONTROL;
            }
            case Tsdu tsdu -> processTsdu(tsdu);
            case TransportFrame transport -> State.DATA;
            default -> mCurrentCallEvent != null ? State.CALL : State.ACTIVE;
        };

        updateChannelType(tetrapol);

        if(mDataChannel && state == State.ACTIVE)
        {
            state = State.DATA;
        }

        if(mChannelType == ChannelProcessor.ChannelType.CONTROL)
        {
            state = State.CONTROL;
        }

        boolean call = state == State.CALL;

        if(call && isEncryptedTrafficChannel())
        {
            state = State.ENCRYPTED;
        }

        Event event = state == State.CONTROL ? Event.DECODE : (call && mCallStarted ? Event.START :
            Event.CONTINUATION);
        broadcast(new DecoderStateEvent(this, event, state));

        mCallStarted = false;

        if(mTrafficChannel)
        {
            if(mLastTrafficActivity == 0 || call || mDataChannel)
            {
                mLastTrafficActivity = tetrapol.getTimestamp();
            }
            else if(tetrapol.getTimestamp() - mLastTrafficActivity > TRAFFIC_HANG_MILLIS)
            {
                requestTeardown();
            }
        }
    }

    /**
     * Requests the teardown of a traffic channel, once.
     */
    private void requestTeardown()
    {
        if(mTrafficChannel && !mTeardownRequested)
        {
            mTeardownRequested = true;
            broadcast(new DecoderStateEvent(this, Event.END, State.TEARDOWN));
        }
    }

    /**
     * Identifies the channel type from the message: the broadcast channel (system information), paging and random
     * access answers, and the TSDUs of the control channel logical channels identify a control channel, and the voice
     * frames and voice or circuit data channel signalling identify a traffic channel.  A control channel stays
     * identified as one, since the traffic channel messages aren't sent on it.
     */
    private void updateChannelType(TetrapolMessage message)
    {
        //A data channel is identified by the control channel that started it, not by its signal
        if(mChannelType == ChannelProcessor.ChannelType.CONTROL || mDataChannel)
        {
            return;
        }

        ChannelProcessor.ChannelType type = switch(message)
        {
            case SystemInfo systemInfo -> ChannelProcessor.ChannelType.CONTROL;
            case PagingMessage paging -> ChannelProcessor.ChannelType.CONTROL;
            case RandomAccessAnswer answer -> ChannelProcessor.ChannelType.CONTROL;
            case VoiceFrame voice -> ChannelProcessor.ChannelType.TRAFFIC;
            case VoiceChannelSignalling vch -> ChannelProcessor.ChannelType.TRAFFIC;
            case CircuitDataSignalling cd -> ChannelProcessor.ChannelType.TRAFFIC;
            case Tsdu tsdu -> switch(tsdu.getChannel())
            {
                case BCH, PCH, RCH, SDCH -> ChannelProcessor.ChannelType.CONTROL;
                case SCH, SCH_TI -> ChannelProcessor.ChannelType.TRAFFIC;
                case null, default -> ChannelProcessor.ChannelType.UNKNOWN;
            };
            default -> ChannelProcessor.ChannelType.UNKNOWN;
        };

        if(type != ChannelProcessor.ChannelType.UNKNOWN)
        {
            mChannelType = type;
        }
    }

    /**
     * Channel type: control, traffic or unknown
     */
    public ChannelProcessor.ChannelType getChannelType()
    {
        return mChannelType;
    }

    private State processVoiceChannelSignalling(VoiceChannelSignalling vch)
    {
        if(vch.isStartSpeech())
        {
            updateCall(vch.getTimestamp(), true);
            return State.CALL;
        }

        if(vch.isChannelFree())
        {
            endCall(vch.getTimestamp());
            return State.ACTIVE;
        }

        return mCurrentCallEvent != null ? State.CALL : State.ACTIVE;
    }

    private void processSystemInfo(SystemInfo systemInfo)
    {
        mSystemInfo = systemInfo;
        mSites.add(systemInfo.getSiteDescription());
    }

    private State processTsdu(Tsdu tsdu)
    {
        TsduType type = tsdu.getTsduType();

        switch(tsdu)
        {
            case GroupActivation activation when isFollowingTrafficChannels() ->
            {
                mTalkgroupsHeard.add(activation.getGroupId());
                mTrafficChannelManager.processChannelGrant(activation.getChannelId(),
                    activation.getDownlinkScrambling(), activation.isEncrypted(), getEventIdentifiers(activation),
                    activation.getTimestamp());
            }
            case GroupActivation activation ->
            {
                mTalkgroupsHeard.add(activation.getGroupId());
                event(activation.isEncrypted() ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP,
                    tsdu, type + " CHANNEL:" + activation.getChannelId() + " SCR:" +
                        activation.getDownlinkScrambling() + " " + KeyReference.format(activation.getKeyReference()));
            }
            case GroupPaging paging ->
            {
                mTalkgroupsHeard.add(paging.getGroupId());
                event(DecodeEventType.PAGE, tsdu, type.name());
            }
            case GroupReject reject -> event(DecodeEventType.RESPONSE, tsdu, type + " " + reject.getCause());
            case ChannelAssignmentTsdu assignment when type == TsduType.D_CALL_CONNECT && isFollowingTrafficChannels() ->
                mTrafficChannelManager.processChannelGrant(assignment.getChannelId(),
                    assignment.getDownlinkScrambling(), assignment.isEncrypted(),
                    getEventIdentifiers(assignment), assignment.getTimestamp());
            case ChannelAssignmentTsdu assignment -> event(type == TsduType.D_CONNECT_DCH ? DecodeEventType.DATA_CALL :
                DecodeEventType.CALL_UNIT_TO_UNIT, tsdu, type + " CHANNEL:" + assignment.getChannelId());
            case CallingAddressTsdu calling -> event(type == TsduType.D_EMERGENCY_NOTIFICATION ?
                DecodeEventType.EMERGENCY : DecodeEventType.CALL_ALERT, tsdu, type.name());
            case CrisisNotification crisis -> event(DecodeEventType.EMERGENCY, tsdu, type.name());
            case RegistrationAck ack -> event(DecodeEventType.REGISTER, tsdu, "REGISTRATION ACCEPTED");
            case RegistrationNak nak -> event(DecodeEventType.REGISTER, tsdu, "REGISTRATION REFUSED " +
                nak.getCause());
            case Datagram datagram -> event(DecodeEventType.SDM, tsdu, type + " REFERENCE:" +
                datagram.getMessageReference());
            case DedicatedDataChannelDescription description ->
            {
                mDataChannels.clear();

                for(int x = 0; x < description.getChannelCount(); x++)
                {
                    mDataChannels.put(description.getChannelId(x), new DataChannel(description.getChannelId(x),
                        description.getUplinkScramblingCode(x), description.getDownlinkScramblingCode(x)));

                    if(isFollowingTrafficChannels())
                    {
                        mTrafficChannelManager.processDataChannel(description.getChannelId(x),
                            description.getDownlinkScramblingCode(x), description.getTimestamp());
                    }
                }
            }
            case NeighbouringCell neighbours ->
            {
                for(int x = 0; x < neighbours.getCellCount(); x++)
                {
                    int currentBaseNetwork = mSystemInfo != null ? mSystemInfo.getBnId() : -1;
                    mNeighbours.put(neighbours.getChannelId(x), new Neighbour(
                        neighbours.getBaseNetworkDescription(x, currentBaseNetwork),
                        neighbours.isSameLocationArea(x) ? "Same" : "Different"));
                }
            }
            case CauseTsdu cause when type == TsduType.D_GROUP_IDLE || type == TsduType.D_GROUP_END ->
            {
                if(mCurrentCallEvent != null)
                {
                    endCall(cause.getTimestamp());
                    event(DecodeEventType.CALL_END, tsdu, type + " " + cause.getCause());
                }

                if(type == TsduType.D_GROUP_END)
                {
                    requestTeardown();
                }

                return State.ACTIVE;
            }
            default ->
            {
                //No events for the remaining TSDUs
            }
        }

        if(type.getMessageType() == TetrapolMessageType.DATA)
        {
            return State.DATA;
        }

        return mCurrentCallEvent != null ? State.CALL : State.ACTIVE;
    }

    /**
     * Creates or updates the voice call on a traffic channel.
     */
    private void updateCall(long timestamp, boolean start)
    {
        if(mCurrentCallEvent == null)
        {
            mCurrentCallEvent = DecodeEvent.builder(DecodeEventType.CALL_GROUP, timestamp)
                .channel(getCurrentChannel())
                .identifiers(getCallIdentifiers())
                .protocol(Protocol.TETRAPOL)
                .details("VOICE")
                .build();
        }
        else
        {
            mCurrentCallEvent.setIdentifierCollection(getCallIdentifiers());
            mCurrentCallEvent.update(timestamp);
        }

        mLastCallActivity = timestamp;
        mCallStarted |= start;
        broadcastCall(timestamp, false);
    }

    private void endCall(long timestamp)
    {
        if(mCurrentCallEvent != null)
        {
            mCurrentCallEvent.end(timestamp);
            broadcastCall(timestamp, true);
            mCurrentCallEvent = null;
        }

        //The talking party ends with the call.  The talkgroup of a traffic channel (from the channel grant) stays for
        //the next transmission on the channel.
        mTalkingParty = null;
        getIdentifierCollection().remove(IdentifierClass.USER, Role.FROM);
    }

    /**
     * Broadcasts the current call.  A traffic channel that the control channel started reports the call to the control
     * channel's traffic channel manager instead, which updates the call event of the channel grant: the control
     * channel and the traffic channel share one event per call, with the talking party decoded on the traffic channel.
     * @param end true when the call ends
     */
    private void broadcastCall(long timestamp, boolean end)
    {
        if(mTrafficChannel && mTrafficChannelManager != null && getCurrentChannel() instanceof TetrapolChannel channel)
        {
            if(end)
            {
                mTrafficChannelManager.processTrafficCallEnd(channel, timestamp);
            }
            else
            {
                mTrafficChannelManager.processTrafficCall(channel, mCurrentCallEvent.getIdentifierCollection(),
                    timestamp);
            }
        }
        else
        {
            broadcast(mCurrentCallEvent);
        }
    }

    /**
     * Indicates if this is a control channel that follows the traffic channels it assigns.
     */
    private boolean isFollowingTrafficChannels()
    {
        return mTrafficChannelManager != null && !mTrafficChannel;
    }

    /**
     * Indicates if this is a traffic channel that the control channel assigned to an encrypted call.
     */
    private boolean isEncryptedTrafficChannel()
    {
        return mTrafficChannel && mTrafficChannelManager != null &&
            getCurrentChannel() instanceof TetrapolChannel channel && mTrafficChannelManager.isEncrypted(channel);
    }

    /**
     * Identifiers of the current call: the decoder identifiers, with the talking party of the call kept for the whole
     * call (the traffic channel signals it at the start and the end of a transmission).
     */
    private IdentifierCollection getCallIdentifiers()
    {
        MutableIdentifierCollection collection = new MutableIdentifierCollection(getIdentifierCollection()
            .getIdentifiers());

        if(mTalkingParty != null && collection.getIdentifiers(Role.FROM).isEmpty())
        {
            collection.update(mTalkingParty);
        }

        return collection.copyOf();
    }

    /**
     * Broadcasts a decode event for the message
     */
    private void event(DecodeEventType type, TetrapolMessage message, String details)
    {
        broadcast(DecodeEvent.builder(type, message.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(getEventIdentifiers(message))
            .protocol(Protocol.TETRAPOL)
            .details(details)
            .build());
    }

    private IdentifierCollection getEventIdentifiers(TetrapolMessage message)
    {
        MutableIdentifierCollection collection = new MutableIdentifierCollection(getIdentifierCollection()
            .getIdentifiers());
        collection.remove(IdentifierClass.USER);

        for(Identifier identifier : message.getIdentifiers())
        {
            collection.update(identifier);

            if(identifier instanceof TetrapolRadioIdentifier radio)
            {
                mRadiosHeard.add(radio.toString());
            }
            else if(identifier instanceof TetrapolTalkgroupIdentifier talkgroup)
            {
                mTalkgroupsHeard.add(talkgroup.getValue());
            }
        }

        return collection.copyOf();
    }

    @Override
    public void reset()
    {
        super.reset();
        mSites.clear();
        mRadiosHeard.clear();
        mTalkgroupsHeard.clear();
        mNeighbours.clear();
        mDataChannels.clear();
        mSystemInfo = null;
        mChannelType = mDataChannel ? ChannelProcessor.ChannelType.DATA :
            ChannelProcessor.ChannelType.UNKNOWN;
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
        ActivitySummary summary = new ActivitySummary("TETRAPOL");
        summary.section("Channel");
        summary.field("Channel Type", switch(mChannelType)
        {
            case CONTROL -> "Control Channel";
            case TRAFFIC -> "Traffic Channel";
            case DATA -> "Dedicated Data Channel";
            default -> "Unknown";
        });


        if(mSystemInfo != null)
        {
            summary.section("System Information");
            summary.field("Country Code", mSystemInfo.getCountryCode());
            summary.field("Network", mSystemInfo.getNetwork());
            summary.field("Base Network", mSystemInfo.getBnId());
            summary.field("Radio Switch", mSystemInfo.getRswId());
            summary.field("Base Station", mSystemInfo.getBsId());
            summary.field("Location Area", mSystemInfo.getLocationArea());
            summary.field("Cell State", mSystemInfo.getCellStateModeDescription());
        }

        if(mChannelType == ChannelProcessor.ChannelType.CONTROL || !mDataChannels.isEmpty())
        {
            summary.section("Dedicated Data Channels");

            if(mDataChannels.isEmpty())
            {
                summary.text("None announced");
            }
            else
            {
                ActivitySummary.Table table = summary.table("Channel", "Frequency", "Uplink SCR", "Downlink SCR");

                for(DataChannel dataChannel : mDataChannels.values())
                {
                    table.row(dataChannel.channelId(), formatFrequency(dataChannel.channelId()),
                        dataChannel.uplinkScramblingCode(), dataChannel.downlinkScramblingCode());
                }
            }
        }

        summary.section("Sites");
        summary.text(mSites.isEmpty() ? "None" : String.join(", ", mSites));

        if(!mNeighbours.isEmpty())
        {
            summary.section("Neighbour Cells");
            ActivitySummary.Table table = summary.table("Channel", "Frequency", "Base Network", "Location Area");

            for(Map.Entry<Integer,Neighbour> entry : mNeighbours.entrySet())
            {
                table.row(entry.getKey(), formatFrequency(entry.getKey()), entry.getValue().baseNetwork(),
                    entry.getValue().locationArea());
            }
        }

        summary.section("Talkgroups");
        summary.text(mTalkgroupsHeard.isEmpty() ? "None" : mTalkgroupsHeard.toString());
        summary.section("Radios");
        summary.text(mRadiosHeard.isEmpty() ? "None" : String.join(", ", mRadiosHeard));
        return summary.toString();
    }

    /**
     * Downlink frequency of the channel ID from the channel map or channel plan, for display.
     */
    private String formatFrequency(int channelId)
    {
        long frequency = mTrafficChannelManager != null ? mTrafficChannelManager.getDownlinkFrequency(channelId) : 0;
        return frequency > 0 ? String.format("%.5f MHz", frequency / 1E6) : "Not Mapped";
    }

    /**
     * Dedicated data channel of the cell
     * @param channelId of the channel
     * @param uplinkScramblingCode of the uplink
     * @param downlinkScramblingCode of the downlink
     */
    private record DataChannel(int channelId, int uplinkScramblingCode, int downlinkScramblingCode)
    {
    }

    /**
     * Neighbour cell of the current cell
     * @param baseNetwork description: same (with the current base network), different, or an adjacent BN list index
     * @param locationArea same or different location area as the current cell
     */
    private record Neighbour(String baseNetwork, String locationArea)
    {
    }
}
