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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.IChannelEventListener;
import io.github.dsheirer.controller.channel.IChannelEventProvider;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.health.CallOutcome;
import io.github.dsheirer.health.CallOutcomes;
import io.github.dsheirer.health.HealthRegistry;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.edacs.channel.EDACSChannel;
import io.github.dsheirer.module.decode.edacs.message.IDataChannelGrant;
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.IDecodeEventProvider;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.util.ThreadPool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Traffic channel manager for EDACS.  Maintains a pool of reusable traffic channels, allocates one for each voice
 * call that the control channel assigns to a working channel, and returns it to the pool when the channel stops.
 *
 * A call is one talkgroup, or called radio, from one calling radio.  The manager keeps one call event for each
 * working channel, which the control channel's updates and the traffic channel's voice both update.
 *
 * A data call is reported as an event only.  There is no decoder for the data, so it does not get a traffic channel.
 *
 * Every method that changes the call state synchronizes on this manager.
 */
public class EDACSTrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    private final static Logger mLog = LoggerFactory.getLogger(EDACSTrafficChannelManager.class);
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    public static final String ENCRYPTED = "ENCRYPTED";
    private static final String TRAFFIC_CHANNEL_GRANT = "Traffic Channel Grant - LCN ";
    private static final String DATA_CHANNEL_GRANT = "Data Channel Grant - LCN ";

    /**
     * Time without a control channel update or voice after which a call event is ended, and after which an update
     * starts a new call event.
     */
    private static final long CALL_STALE_MS = 3000;

    /**
     * Time without a control channel update or voice after which the traffic channel is stopped.
     */
    private static final long CALL_TEARDOWN_MS = 5000;
    private static final long CALL_UPDATE_BROADCAST_INTERVAL_MS = 1000;

    /**
     * Time after a call ends on a working channel during which an update for that call is ignored.  The control
     * channel's last updates for a call arrive up to about a second after the site has dropped the channel.
     */
    private static final long ENDED_CALL_UPDATE_HOLDOFF_MS = 2000;

    /**
     * Timeslot value in the call outcome key of a call that was replaced while it waited for a traffic channel.  EDACS
     * has no timeslots, and the call on a working channel is counted with timeslot 0.
     */
    private static final int PENDING_CALL_TIMESLOT = 1;

    private final int mTrafficChannelPoolSize;
    private final Queue<Channel> mAvailableTrafficChannelQueue = new ConcurrentLinkedQueue<>();
    private final Map<EDACSChannel, Channel> mAllocatedTrafficChannelMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, DecodeEvent> mChannelGrantEventMap = new ConcurrentHashMap<>();

    /**
     * Time of the last control channel update or voice frame of the call on each working channel
     */
    private final Map<EDACSChannel, Long> mLastActivityTimestampMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, Long> mLastGrantBroadcastTimestampMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, PendingChannelGrant> mPendingChannelGrantMap = new ConcurrentHashMap<>();

    /**
     * Event of the data call in progress on each working channel
     */
    private final Map<EDACSChannel, DataCall> mDataCallMap = new ConcurrentHashMap<>();

    /**
     * The last call that ended on each working channel
     */
    private final Map<EDACSChannel, EndedCall> mEndedCallMap = new ConcurrentHashMap<>();

    /**
     * Working channels whose traffic channel is stopping
     */
    private final Set<EDACSChannel> mStoppingSet = ConcurrentHashMap.newKeySet();
    private final Set<EDACSChannel> mStaleCallSet = ConcurrentHashMap.newKeySet();
    private final Set<EDACSChannel> mPendingTeardownSet = ConcurrentHashMap.newKeySet();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private volatile List<Channel> mManagedTrafficChannels = Collections.emptyList();
    private DecodeConfigEDACS mDecodeConfig;
    private Channel mParentChannel;
    private String mPreferredTuner;
    private CallOutcomes mCallOutcomes;
    private ScheduledFuture<?> mStaleCallMonitorFuture;
    private boolean mStopped;
    private Listener<ChannelEvent> mChannelEventListener;
    private Listener<IDecodeEvent> mDecodeEventListener;

    /**
     * Constructs an instance
     * @param trafficChannelPoolSize maximum number of simultaneous traffic channels
     */
    public EDACSTrafficChannelManager(int trafficChannelPoolSize)
    {
        mTrafficChannelPoolSize = trafficChannelPoolSize;
    }

    /**
     * Calls this control channel announced and what became of each, for node health reports, by logical channel
     * number.  A call is what this manager makes a call event for.
     */
    private CallOutcomes calls()
    {
        if(mCallOutcomes == null)
        {
            mCallOutcomes = new CallOutcomes(HealthRegistry.getInstance().calls(mParentChannel));
        }

        return mCallOutcomes;
    }

    /**
     * Not used.  A traffic channel is stopped when its call ends, not when the control channel changes frequency.
     */
    @Override
    protected void processControlFrequencyUpdate(long previous, long current, Channel channel)
    {
    }

    /**
     * Processes a voice call assignment or update.  Allocates a traffic channel and creates the call event for a new
     * call, or updates the call event for a call in progress.
     *
     * @param message assignment or update
     * @param identifierCollection with the TO and FROM identifiers of the call
     * @param edacsChannel working channel
     */
    public synchronized void processChannelGrant(IVoiceChannelGrant message, IdentifierCollection identifierCollection,
                                                 EDACSChannel edacsChannel)
    {
        if(mStopped || edacsChannel == null || identifierCollection == null)
        {
            return;
        }

        //The last updates for a call arrive up to a second after the call has ended.  They are not a new call.
        if(message.isUpdate() && isEndedCall(edacsChannel, identifierCollection, message.getTimestamp()))
        {
            return;
        }

        //A voice call on the working channel ends the data call that it had
        endDataCall(edacsChannel);

        //The traffic channel of the previous call is still stopping: start this call when it has stopped
        Channel stoppingTrafficChannel = mStoppingSet.contains(edacsChannel) ?
            mAllocatedTrafficChannelMap.get(edacsChannel) : null;

        if(stoppingTrafficChannel != null)
        {
            setPendingChannelGrant(message, identifierCollection, edacsChannel);

            //A traffic channel that the site dropped stops by itself.  It is asked to stop as well, once.
            if(mPendingTeardownSet.add(edacsChannel))
            {
                broadcast(new ChannelEvent(stoppingTrafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
            }

            return;
        }

        DecodeEvent existingEvent = mChannelGrantEventMap.get(edacsChannel);

        if(existingEvent != null)
        {
            boolean sameCall = isSameCall(identifierCollection, existingEvent.getIdentifierCollection());

            if(sameCall && !isStale(existingEvent, message.getTimestamp()))
            {
                //Same talkgroup from the same radio on the same LCN: an update for the call in progress
                mLastActivityTimestampMap.put(edacsChannel, message.getTimestamp());
                mStaleCallSet.remove(edacsChannel);
                mPendingTeardownSet.remove(edacsChannel);
                existingEvent.update(message.getTimestamp());

                //The call may have found no traffic channel free, or its start may have been rejected: try again,
                //once each broadcast interval.  The control channel repeats the update about five times a second.
                if(!mAllocatedTrafficChannelMap.containsKey(edacsChannel) && edacsChannel.getDownlinkFrequency() != 0 &&
                    isBroadcastDue(edacsChannel, message.getTimestamp()))
                {
                    startTrafficChannel(message, edacsChannel, existingEvent, false);
                }

                broadcastGrantUpdate(edacsChannel, existingEvent, message.getTimestamp());
                return;
            }

            //Another talkgroup, or another radio on the same talkgroup, is a new call that ends this one
            if(!sameCall)
            {
                addEndedCall(edacsChannel, existingEvent.getIdentifierCollection(), message.getTimestamp());
            }
            else if(getIdentifier(identifierCollection, Role.FROM) == null)
            {
                //An update that does not name the calling radio: the call keeps the radio that it had
                identifierCollection = existingEvent.getIdentifierCollection();
            }

            Channel previousTrafficChannel = mAllocatedTrafficChannelMap.get(edacsChannel);

            if(previousTrafficChannel != null)
            {
                //A traffic channel has the identifiers of one call, so stop it and start this call when it has
                //stopped
                mStoppingSet.add(edacsChannel);
                setPendingChannelGrant(message, identifierCollection, edacsChannel);
                mPendingTeardownSet.add(edacsChannel);
                broadcast(new ChannelEvent(previousTrafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
                return;
            }

            //The previous call had no traffic channel, so this is the last broadcast of its event
            broadcast(existingEvent);
        }

        //A call that ended on this LCN and is assigned again is a call to follow.  The radio has to be the same: a
        //call that names no radio does not clear the way for the trailing updates of one that did.
        EndedCall endedCall = mEndedCallMap.get(edacsChannel);

        if(endedCall != null && Objects.equals(endedCall.to(), getIdentifier(identifierCollection, Role.TO)) &&
            Objects.equals(endedCall.from(), getIdentifier(identifierCollection, Role.FROM)))
        {
            mEndedCallMap.remove(edacsChannel);
        }

        String callKey = CallOutcomes.key(edacsChannel.getChannelNumber(), 0);

        DecodeEvent grantEvent = DecodeEvent.builder(message.getCallEventType(), message.getTimestamp())
                .channel(edacsChannel)
                .details(TRAFFIC_CHANNEL_GRANT + edacsChannel.getChannelNumber())
                .identifiers(identifierCollection)
                .protocol(Protocol.EDACS)
                .build();

        mChannelGrantEventMap.put(edacsChannel, grantEvent);
        mLastActivityTimestampMap.put(edacsChannel, message.getTimestamp());
        mLastGrantBroadcastTimestampMap.put(edacsChannel, message.getTimestamp());
        mStaleCallSet.remove(edacsChannel);
        mPendingTeardownSet.remove(edacsChannel);

        if(edacsChannel.getDownlinkFrequency() == 0)
        {
            grantEvent.setDetails("Invalid Channel Map - No Frequency For LCN " +
                    edacsChannel.getChannelNumber());
            calls().tally(callKey, true, CallOutcome.NO_FREQUENCY);
            broadcast(grantEvent);
            return;
        }

        if(!startTrafficChannel(message, edacsChannel, grantEvent, true))
        {
            grantEvent.setDetails(MAX_TRAFFIC_CHANNELS_EXCEEDED);
            calls().tally(callKey, true, CallOutcome.NO_RECORDER);
        }

        broadcast(grantEvent);
    }

    /**
     * Processes a data call assignment.  Creates an event for a new data call, or updates the event of the data call in
     * progress when the control channel repeats the assignment.  The call is not counted in the node health reports,
     * because it is not a call that this manager could have recorded.
     *
     * @param message assignment
     * @param identifierCollection with the identifiers of the call
     * @param edacsChannel working channel
     */
    public synchronized void processDataCall(IDataChannelGrant message, IdentifierCollection identifierCollection,
                                             EDACSChannel edacsChannel)
    {
        if(mStopped)
        {
            return;
        }

        long timestamp = message.getTimestamp();
        String details = DATA_CHANNEL_GRANT + edacsChannel.getChannelNumber() + " - " + message.getDataCallDetails();
        DataCall dataCall = mDataCallMap.get(edacsChannel);

        if(dataCall != null)
        {
            DecodeEvent event = dataCall.event();

            if(details.equals(event.getDetails()) && !isStale(event, timestamp) &&
                isSameCall(identifierCollection, event.getIdentifierCollection()))
            {
                event.update(timestamp);

                if(timestamp - dataCall.lastBroadcast() >= CALL_UPDATE_BROADCAST_INTERVAL_MS)
                {
                    mDataCallMap.put(edacsChannel, new DataCall(event, timestamp));
                    broadcast(event);
                }

                return;
            }

            endDataCall(edacsChannel);
        }

        DecodeEvent event = DecodeEvent.builder(DecodeEventType.DATA_CALL, timestamp)
            .channel(edacsChannel)
            .details(details)
            .identifiers(identifierCollection)
            .protocol(Protocol.EDACS)
            .build();
        mDataCallMap.put(edacsChannel, new DataCall(event, timestamp));
        broadcast(event);
    }

    /**
     * Ends the data call on a working channel, if it has one.  The event keeps the time of its last assignment as its
     * end time.  This is its last broadcast.
     */
    private void endDataCall(EDACSChannel edacsChannel)
    {
        DataCall dataCall = mDataCallMap.remove(edacsChannel);

        if(dataCall != null)
        {
            broadcast(dataCall.event());
        }
    }

    /**
     * Starts a traffic channel for a call, if the pool has one.
     * @param message assignment or update of the call
     * @param edacsChannel working channel
     * @param event of the call
     * @param newCall true to count a new call, false for a call that has been counted
     * @return true if a traffic channel was started
     */
    private boolean startTrafficChannel(IVoiceChannelGrant message, EDACSChannel edacsChannel, DecodeEvent event,
                                        boolean newCall)
    {
        Channel trafficChannel = mAvailableTrafficChannelQueue.poll();

        if(trafficChannel == null)
        {
            return false;
        }

        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(edacsChannel.getDownlinkFrequency());
        sourceConfig.setPreferredTuner(mPreferredTuner);
        trafficChannel.setSourceConfiguration(sourceConfig);
        trafficChannel.setDecodeConfiguration(getTrafficDecodeConfiguration(message));
        mAllocatedTrafficChannelMap.put(edacsChannel, trafficChannel);
        event.setDetails(TRAFFIC_CHANNEL_GRANT + edacsChannel.getChannelNumber());

        //Counted before the request, because a rejected start is reported while the request is posted
        calls().tally(CallOutcomes.key(edacsChannel.getChannelNumber(), 0), newCall, CallOutcome.RECORDED);
        getInterModuleEventBus().post(new ChannelStartProcessingRequest(trafficChannel, edacsChannel,
            event.getIdentifierCollection(), this));
        return true;
    }

    /**
     * Holds a call that is waiting for the traffic channel of the previous call on its working channel to stop.  A
     * waiting call that is replaced by another is counted as a call without a recorder, under its own key.
     */
    private void setPendingChannelGrant(IVoiceChannelGrant message, IdentifierCollection identifierCollection,
                                        EDACSChannel edacsChannel)
    {
        PendingChannelGrant waiting = mPendingChannelGrantMap.get(edacsChannel);

        if(waiting != null)
        {
            if(isSameCall(identifierCollection, waiting.identifierCollection()))
            {
                //An update that does not name the calling radio must not take the radio from the call
                if(getIdentifier(identifierCollection, Role.FROM) == null)
                {
                    identifierCollection = waiting.identifierCollection();
                }
            }
            else
            {
                addEndedCall(edacsChannel, waiting.identifierCollection(), message.getTimestamp());
                calls().tally(CallOutcomes.key(edacsChannel.getChannelNumber(), PENDING_CALL_TIMESLOT), true,
                    CallOutcome.NO_RECORDER);
            }
        }

        mPendingChannelGrantMap.put(edacsChannel, new PendingChannelGrant(message, identifierCollection, edacsChannel));
    }

    /**
     * Creates the pool of traffic channels.  Each traffic channel is reused for one call after another.
     * @param parentChannel control channel
     * @param decodeConfig of the control channel
     */
    public void createTrafficChannels(Channel parentChannel, DecodeConfiguration decodeConfig)
    {
        if(decodeConfig instanceof DecodeConfigEDACS edacsConfig)
        {
            mDecodeConfig = edacsConfig;
        }

        //Traffic channels use the control channel's preferred tuner, and this control channel's calls are counted for
        //node health reports
        mParentChannel = parentChannel;
        mPreferredTuner = getPreferredTuner(parentChannel);
        calls();

        List<Channel> trafficChannelList = new ArrayList<>();

        for(int x = 0; x < mTrafficChannelPoolSize; x++)
        {
            Channel trafficChannel = new Channel("EDACS-T-" + parentChannel.getName(), Channel.ChannelType.TRAFFIC);
            trafficChannel.setParentChannel(parentChannel);
            trafficChannel.setAliasListName(parentChannel.getAliasListName());
            trafficChannel.setSystem(parentChannel.getSystem());
            trafficChannel.setSite(parentChannel.getSite());
            trafficChannel.setDecodeConfiguration(decodeConfig);
            trafficChannel.setEventLogConfiguration(parentChannel.getEventLogConfiguration());
            trafficChannel.setRecordConfiguration(parentChannel.getRecordConfiguration());
            trafficChannelList.add(trafficChannel);
        }

        mAvailableTrafficChannelQueue.addAll(trafficChannelList);
        mManagedTrafficChannels = Collections.unmodifiableList(trafficChannelList);
    }

    /**
     * Creates the decode configuration for the traffic channel of a call: analog or ProVoice.
     */
    private DecodeConfigEDACS getTrafficDecodeConfiguration(IVoiceChannelGrant message)
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setTrafficChannel(true);
        config.setVoiceMode(mDecodeConfig.resolveVoiceMode(message.isDigital()));
        config.setProVoiceVoiceMarker(mDecodeConfig.getProVoiceVoiceMarker());
        return config;
    }

    private void broadcast(DecodeEvent decodeEvent)
    {
        if(mDecodeEventListener != null)
        {
            mDecodeEventListener.receive(decodeEvent);
        }
    }

    @Override
    public Listener<ChannelEvent> getChannelEventListener()
    {
        return mTrafficChannelTeardownMonitor;
    }

    private void broadcast(ChannelEvent channelEvent)
    {
        if(mChannelEventListener != null)
        {
            mChannelEventListener.receive(channelEvent);
        }
    }

    @Override
    public void setChannelEventListener(Listener<ChannelEvent> listener)
    {
        mChannelEventListener = listener;
    }

    @Override
    public void removeChannelEventListener()
    {
        mChannelEventListener = null;
    }

    @Override
    public synchronized void reset()
    {
        mLastActivityTimestampMap.clear();
        mLastGrantBroadcastTimestampMap.clear();
        mPendingChannelGrantMap.clear();
        mEndedCallMap.clear();
        mDataCallMap.clear();
        mStaleCallSet.clear();
        mPendingTeardownSet.clear();
    }

    @Override
    public synchronized void start()
    {
        mStopped = false;

        if(mStaleCallMonitorFuture == null || mStaleCallMonitorFuture.isCancelled())
        {
            mStaleCallMonitorFuture = ThreadPool.SCHEDULED.scheduleAtFixedRate(this::checkStaleCalls,
                    1, 1, TimeUnit.SECONDS);
        }
    }

    @Override
    public synchronized void stop()
    {
        if(mStaleCallMonitorFuture != null)
        {
            mStaleCallMonitorFuture.cancel(true);
            mStaleCallMonitorFuture = null;
        }

        //No call starts a traffic channel after the stop, and none is left waiting for one
        mStopped = true;
        mPendingChannelGrantMap.clear();
        mDataCallMap.keySet().forEach(this::endDataCall);
        mStoppingSet.addAll(mAllocatedTrafficChannelMap.keySet());
        mPendingTeardownSet.addAll(mAllocatedTrafficChannelMap.keySet());
        List<Channel> channels = new ArrayList<>(mAllocatedTrafficChannelMap.values());

        for(Channel channel : channels)
        {
            mLog.debug("Stopping EDACS traffic channel: {}", channel);
            broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Runs the stale call check on the timer.
     */
    private void checkStaleCalls()
    {
        checkStaleCalls(System.currentTimeMillis());
    }

    /**
     * Ends the call event of each call that has had no control channel update or voice within the stale call time,
     * and stops the traffic channel of each call that has had neither within the teardown time.  Ends each data call
     * that has not been assigned again within the stale call time.
     * @param now current time
     */
    synchronized void checkStaleCalls(long now)
    {
        for(Map.Entry<EDACSChannel, DataCall> entry : mDataCallMap.entrySet())
        {
            if(isStale(entry.getValue().event(), now))
            {
                endDataCall(entry.getKey());
            }
        }

        for(Map.Entry<EDACSChannel, Long> entry : mLastActivityTimestampMap.entrySet())
        {
            EDACSChannel edacsChannel = entry.getKey();
            long lastActivityTimestamp = entry.getValue();
            long age = now - lastActivityTimestamp;

            if(age >= CALL_STALE_MS && mStaleCallSet.add(edacsChannel))
            {
                DecodeEvent event = mChannelGrantEventMap.get(edacsChannel);

                if(event != null)
                {
                    //The traffic channel may have reported the end of the voice after the last activity
                    event.end(Math.max(lastActivityTimestamp, event.getTimeEnd()));
                    broadcast(event);
                }
            }

            if(age >= CALL_TEARDOWN_MS && mPendingTeardownSet.add(edacsChannel))
            {
                Channel trafficChannel = mAllocatedTrafficChannelMap.get(edacsChannel);

                if(trafficChannel != null)
                {
                    broadcast(new ChannelEvent(trafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
                }
                else
                {
                    //No traffic channel (start was rejected) - nothing to stop, so drop the call state
                    clearChannelState(edacsChannel);
                }
            }
        }
    }

    /**
     * Finds the working channel that the traffic channel is allocated to.
     * @param trafficChannel to find
     * @return working channel, or null
     */
    private EDACSChannel getEDACSChannel(Channel trafficChannel)
    {
        for(Map.Entry<EDACSChannel, Channel> entry : mAllocatedTrafficChannelMap.entrySet())
        {
            if(entry.getValue() == trafficChannel)
            {
                return entry.getKey();
            }
        }

        return null;
    }

    /**
     * Finds the working channel and call event that a traffic channel reports its activity for.  A traffic channel
     * that is not allocated, or that is stopping, has none: its call has ended.
     * @param trafficChannel that reports
     * @return working channel and its call event, or null
     */
    private Map.Entry<EDACSChannel, DecodeEvent> getCall(Channel trafficChannel)
    {
        EDACSChannel edacsChannel = getEDACSChannel(trafficChannel);

        if(edacsChannel == null || mStoppingSet.contains(edacsChannel))
        {
            return null;
        }

        DecodeEvent event = mChannelGrantEventMap.get(edacsChannel);
        return event != null ? Map.entry(edacsChannel, event) : null;
    }

    /**
     * Updates the call event for a traffic channel that decoded voice.  Voice keeps the call alive as a control
     * channel update does.
     * @param trafficChannel that decoded the voice
     * @param timestamp of the voice message
     */
    public synchronized void processTrafficVoice(Channel trafficChannel, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(trafficChannel);

        if(call != null)
        {
            mLastActivityTimestampMap.put(call.getKey(), timestamp);
            mStaleCallSet.remove(call.getKey());
            mPendingTeardownSet.remove(call.getKey());
            call.getValue().update(timestamp);
            broadcastGrantUpdate(call.getKey(), call.getValue(), timestamp);
        }
    }

    /**
     * Marks the call event for a traffic channel as encrypted, once the traffic channel finds its voice encrypted.
     * @param trafficChannel that found the voice encrypted
     */
    public synchronized void processTrafficEncrypted(Channel trafficChannel)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(trafficChannel);

        if(call != null)
        {
            DecodeEvent event = call.getValue();
            String details = event.getDetails();

            if(details == null || !details.startsWith(ENCRYPTED))
            {
                event.setDetails(details == null ? ENCRYPTED : ENCRYPTED + " - " + details);
                event.setDecodeEventType(switch(event.getEventType())
                {
                    case CALL_UNIT_TO_UNIT -> DecodeEventType.CALL_UNIT_TO_UNIT_ENCRYPTED;
                    case CALL_INTERCONNECT -> DecodeEventType.CALL_INTERCONNECT_ENCRYPTED;
                    default -> DecodeEventType.CALL_GROUP_ENCRYPTED;
                });
                calls().tally(CallOutcomes.key(call.getKey().getChannelNumber(), 0), false, CallOutcome.ENCRYPTED);
            }
        }
    }

    /**
     * Ends the call event for a traffic channel when its voice stops.
     * @param trafficChannel whose voice stopped
     * @param timestamp of the end of the voice
     */
    public synchronized void processTrafficCallEnd(Channel trafficChannel, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(trafficChannel);

        if(call != null)
        {
            call.getValue().end(timestamp);
            broadcast(call.getValue());
        }
    }

    /**
     * Ends the call event for a traffic channel when the site drops the channel, and remembers the drop so that the
     * updates still arriving from the control channel for that call are not taken for a new call.
     * @param trafficChannel that decoded the channel drop
     * @param timestamp of the channel drop
     */
    public synchronized void processTrafficChannelDrop(Channel trafficChannel, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(trafficChannel);

        if(call != null)
        {
            DecodeEvent event = call.getValue();
            addEndedCall(call.getKey(), event.getIdentifierCollection(), timestamp);
            mStoppingSet.add(call.getKey());
            event.end(timestamp);
            broadcast(event);
        }
    }

    /**
     * Indicates if the call event has not been updated within the stale call time.
     */
    private static boolean isStale(DecodeEvent event, long timestamp)
    {
        long lastUpdate = event.getTimeEnd() > 0 ? event.getTimeEnd() : event.getTimeStart();
        return timestamp - lastUpdate > CALL_STALE_MS;
    }

    /**
     * Broadcasts an updated call event, at most once each broadcast interval.
     */
    private void broadcastGrantUpdate(EDACSChannel edacsChannel, DecodeEvent event, long timestamp)
    {
        if(isBroadcastDue(edacsChannel, timestamp))
        {
            mLastGrantBroadcastTimestampMap.put(edacsChannel, timestamp);
            broadcast(event);
        }
    }

    private boolean isBroadcastDue(EDACSChannel edacsChannel, long timestamp)
    {
        return timestamp - mLastGrantBroadcastTimestampMap.getOrDefault(edacsChannel, 0L) >=
            CALL_UPDATE_BROADCAST_INTERVAL_MS;
    }

    /**
     * Remembers a call that ended on the working channel, so that its trailing updates are not taken for a new call.
     * @param edacsChannel working channel
     * @param identifierCollection of the call
     * @param timestamp of the end of the call
     */
    private void addEndedCall(EDACSChannel edacsChannel, IdentifierCollection identifierCollection, long timestamp)
    {
        mEndedCallMap.put(edacsChannel, new EndedCall(getIdentifier(identifierCollection, Role.TO),
            getIdentifier(identifierCollection, Role.FROM), timestamp));
    }

    /**
     * Indicates if the identifiers of a message are the ones of the call that ended on the working channel within
     * the hold-off time.
     */
    private boolean isEndedCall(EDACSChannel edacsChannel, IdentifierCollection identifierCollection, long timestamp)
    {
        EndedCall endedCall = mEndedCallMap.get(edacsChannel);

        return endedCall != null && timestamp - endedCall.timestamp() <= ENDED_CALL_UPDATE_HOLDOFF_MS &&
            isSameCall(identifierCollection, endedCall.to(), endedCall.from());
    }

    /**
     * Removes all of the state for a working channel, including its call event and any pending assignment.
     */
    private void clearChannelState(EDACSChannel edacsChannel)
    {
        clearCompletedChannelState(edacsChannel);
        mChannelGrantEventMap.remove(edacsChannel);
        mPendingChannelGrantMap.remove(edacsChannel);
    }

    /**
     * Removes the state for a working channel whose traffic channel has stopped.
     */
    private void clearCompletedChannelState(EDACSChannel edacsChannel)
    {
        mAllocatedTrafficChannelMap.remove(edacsChannel);
        mStoppingSet.remove(edacsChannel);
        mLastActivityTimestampMap.remove(edacsChannel);
        mLastGrantBroadcastTimestampMap.remove(edacsChannel);
        mStaleCallSet.remove(edacsChannel);
        mPendingTeardownSet.remove(edacsChannel);
    }

    /**
     * Indicates if the identifiers of a message are the ones of a call: the same talkgroup, or called radio, from the
     * same calling radio.  A message without a calling radio does not say that it is another call.  A message with
     * one, for a call that has none, does.
     * @param message identifiers of the assignment or update
     * @param call identifiers of the call
     */
    private static boolean isSameCall(IdentifierCollection message, IdentifierCollection call)
    {
        return isSameCall(message, getIdentifier(call, Role.TO), getIdentifier(call, Role.FROM));
    }

    private static boolean isSameCall(IdentifierCollection message, Identifier to, Identifier from)
    {
        Identifier messageFrom = getIdentifier(message, Role.FROM);
        return Objects.equals(getIdentifier(message, Role.TO), to) && (messageFrom == null || messageFrom.equals(from));
    }

    /**
     * First identifier with the role, or null.
     */
    private static Identifier getIdentifier(IdentifierCollection collection, Role role)
    {
        List<Identifier> identifiers = collection.getIdentifiers(role);
        return identifiers.isEmpty() ? null : identifiers.getFirst();
    }

    @Override
    public void addDecodeEventListener(Listener<IDecodeEvent> listener)
    {
        mDecodeEventListener = listener;
    }

    @Override
    public void removeDecodeEventListener(Listener<IDecodeEvent> listener)
    {
        mDecodeEventListener = null;
    }

    /**
     * Returns a traffic channel to the pool when it stops or when its start is rejected, and then starts any call
     * that was waiting for the working channel.
     */
    public class TrafficChannelTeardownMonitor implements Listener<ChannelEvent>
    {
        @Override
        public void receive(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            //Channel events for every channel arrive here.  The lock is only taken for this manager's own traffic
            //channels.
            if(channel.isTrafficChannel() && mManagedTrafficChannels.contains(channel) &&
                (channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP ||
                 channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED))
            {
                synchronized(EDACSTrafficChannelManager.this)
                {
                    process(channelEvent);
                }
            }
        }

        private void process(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            switch(channelEvent.getEvent())
            {
                case NOTIFICATION_PROCESSING_STOP:
                    EDACSChannel toRemove = getEDACSChannel(channel);

                    if(toRemove != null)
                    {
                        PendingChannelGrant pendingGrant = mPendingChannelGrantMap.remove(toRemove);
                        clearCompletedChannelState(toRemove);
                        mAvailableTrafficChannelQueue.add(channel);

                        DecodeEvent event = mChannelGrantEventMap.remove(toRemove);

                        //The event keeps the end time of its last activity.  This is its last broadcast.
                        if(event != null)
                        {
                            broadcast(event);
                        }

                        if(pendingGrant != null)
                        {
                            processChannelGrant(pendingGrant.message(), pendingGrant.identifierCollection(),
                                pendingGrant.edacsChannel());
                        }
                    }
                    break;
                case NOTIFICATION_PROCESSING_START_REJECTED:
                    EDACSChannel rejected = getEDACSChannel(channel);

                    if(rejected != null)
                    {
                        calls().rejected(CallOutcomes.key(rejected.getChannelNumber(), 0));
                        mAllocatedTrafficChannelMap.remove(rejected);
                        mStoppingSet.remove(rejected);
                        PendingChannelGrant pendingGrant = mPendingChannelGrantMap.remove(rejected);
                        mAvailableTrafficChannelQueue.add(channel);

                        //The call event stays, so that the updates that follow for this call do not create another.
                        //The stale call check ends it.
                        DecodeEvent event = mChannelGrantEventMap.get(rejected);

                        if(event != null)
                        {
                            if(channelEvent.getDescription() != null)
                            {
                                event.setDetails(channelEvent.getDescription() + " - " + event.getDetails());
                            }
                            else
                            {
                                event.setDetails(CHANNEL_START_REJECTED + " - " + event.getDetails());
                            }
                            broadcast(event);
                        }

                        if(pendingGrant != null)
                        {
                            processChannelGrant(pendingGrant.message(), pendingGrant.identifierCollection(),
                                pendingGrant.edacsChannel());
                        }
                    }
                    break;
            }
        }
    }

    /**
     * A call that ended on a working channel.
     * @param to talkgroup or radio that was called
     * @param from radio that called, or null
     * @param timestamp of the end of the call
     */
    private record EndedCall(Identifier to, Identifier from, long timestamp)
    {
    }

    /**
     * A data call in progress on a working channel.
     * @param event of the call
     * @param lastBroadcast time of the last broadcast of the event
     */
    private record DataCall(DecodeEvent event, long lastBroadcast)
    {
    }

    private record PendingChannelGrant(IVoiceChannelGrant message, IdentifierCollection identifierCollection,
                                       EDACSChannel edacsChannel)
    {
    }
}
