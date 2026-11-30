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
import io.github.dsheirer.module.decode.edacs.message.ea.VoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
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
 * The control channel repeats the assignment as updates for as long as a call runs.  The manager keeps one call event
 * for each working channel, which the control channel's updates and the traffic channel's voice both update.
 *
 * The call state is changed by the control channel, the traffic channels, the stale call timer and channel stop
 * notifications, each on its own thread.  Every method that changes it synchronizes on this manager.
 */
public class EDACSTrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    private final static Logger mLog = LoggerFactory.getLogger(EDACSTrafficChannelManager.class);
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    public static final String ENCRYPTED = "ENCRYPTED";

    /**
     * Time without an update after which a call event is ended, and after which an update starts a new call event.
     */
    private static final long CALL_STALE_MS = 3000;

    /**
     * Time without an update after which the traffic channel is stopped.
     */
    private static final long CALL_TEARDOWN_MS = 5000;
    private static final long CALL_UPDATE_BROADCAST_INTERVAL_MS = 1000;

    /**
     * Time after the site drops a working channel during which an update for the same call is ignored.  The control
     * channel's last updates for a call arrive up to about a second after the drop.
     */
    private static final long CHANNEL_DROP_UPDATE_HOLDOFF_MS = 2000;

    /**
     * Timeslot value in the call outcome key of a call that was replaced while it waited for a traffic channel.  EDACS
     * has no timeslots, and the call on a working channel is counted with timeslot 0.
     */
    private static final int PENDING_CALL_TIMESLOT = 1;

    private final int mTrafficChannelPoolSize;
    private final Queue<Channel> mAvailableTrafficChannelQueue = new ConcurrentLinkedQueue<>();
    private final Set<Channel> mAvailableTrafficChannelSet = ConcurrentHashMap.newKeySet();
    private final Map<EDACSChannel, Channel> mAllocatedTrafficChannelMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, DecodeEvent> mChannelGrantEventMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, Long> mLastGrantTimestampMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, Long> mLastGrantBroadcastTimestampMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, PendingChannelGrant> mPendingChannelGrantMap = new ConcurrentHashMap<>();
    private final Map<EDACSChannel, ChannelDrop> mChannelDropMap = new ConcurrentHashMap<>();
    private final Set<EDACSChannel> mStaleCallSet = ConcurrentHashMap.newKeySet();
    private final Set<EDACSChannel> mPendingTeardownSet = ConcurrentHashMap.newKeySet();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private volatile List<Channel> mManagedTrafficChannels = Collections.emptyList();
    private DecodeConfigEDACS mDecodeConfig;
    private Channel mParentChannel;
    private String mPreferredTuner;
    private CallOutcomes mCallOutcomes;
    private ScheduledFuture<?> mStaleCallMonitorFuture;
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
    public synchronized void processChannelGrant(VoiceChannelGrant message, IdentifierCollection identifierCollection,
                                                 EDACSChannel edacsChannel)
    {
        if(edacsChannel == null || identifierCollection == null)
        {
            return;
        }

        //The control channel sends an assignment for a new call and then updates for as long as it runs, and the last
        //update or two arrive up to a second after the site has dropped the working channel.  Those are not a new
        //call: ignore them, or the traffic channel is started again on a frequency that has gone quiet.  The update
        //has to be for the same talkgroup from the same radio: an update from another radio is a new call whose
        //assignment was missed.  The same radio keying again on the same LCN within the hold-off, with its
        //assignment missed, cannot be told apart from a trailing update and is joined when the hold-off ends.
        ChannelDrop drop = mChannelDropMap.get(edacsChannel);

        if(drop != null)
        {
            if(message.isUpdate() && message.getTimestamp() - drop.timestamp() <= CHANNEL_DROP_UPDATE_HOLDOFF_MS &&
                Objects.equals(drop.to(), getIdentifier(identifierCollection, Role.TO)) &&
                Objects.equals(drop.from(), getIdentifier(identifierCollection, Role.FROM)))
            {
                return;
            }

            mChannelDropMap.remove(edacsChannel);

            //A new call on this LCN while the dropped traffic channel is still stopping: start it when the stop
            //completes.  Left to fall through it would update the call that just ended, and be lost with it.
            if(mAllocatedTrafficChannelMap.containsKey(edacsChannel))
            {
                setPendingChannelGrant(message, identifierCollection, edacsChannel);
                return;
            }
        }

        DecodeEvent existingEvent = mChannelGrantEventMap.get(edacsChannel);

        if(existingEvent != null)
        {
            if(isSameTalkgroup(identifierCollection, existingEvent.getIdentifierCollection()) &&
                !isStale(existingEvent, message.getTimestamp()))
            {
                //Same talkgroup on the same LCN: an update for the call in progress
                mLastGrantTimestampMap.put(edacsChannel, message.getTimestamp());
                mStaleCallSet.remove(edacsChannel);
                mPendingTeardownSet.remove(edacsChannel);
                existingEvent.update(message.getTimestamp());
                broadcastGrantUpdate(edacsChannel, existingEvent, message.getTimestamp());
                return;
            }
            else
            {
                //Another talkgroup on the same LCN: stop the previous call's traffic channel and start this call
                //when the stop completes
                if(mAllocatedTrafficChannelMap.containsKey(edacsChannel))
                {
                    Channel previousTrafficChannel = mAllocatedTrafficChannelMap.get(edacsChannel);
                    setPendingChannelGrant(message, identifierCollection, edacsChannel);
                    mPendingTeardownSet.add(edacsChannel);
                    broadcast(new ChannelEvent(previousTrafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
                    return;
                }
            }
        }

        String callKey = CallOutcomes.key(edacsChannel.getChannelNumber(), 0);

        DecodeEvent grantEvent = DecodeEvent.builder(DecodeEventType.CALL, message.getTimestamp())
                .channel(edacsChannel)
                .details("Traffic Channel Grant - LCN " + edacsChannel.getChannelNumber())
                .identifiers(identifierCollection)
                .protocol(Protocol.EDACS)
                .build();

        mChannelGrantEventMap.put(edacsChannel, grantEvent);
        mLastGrantTimestampMap.put(edacsChannel, message.getTimestamp());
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

        Channel trafficChannel = pollAvailableTrafficChannel();

        if(trafficChannel == null)
        {
            grantEvent.setDetails(MAX_TRAFFIC_CHANNELS_EXCEEDED);
            calls().tally(callKey, true, CallOutcome.NO_RECORDER);
            broadcast(grantEvent);
            return;
        }

        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(edacsChannel.getDownlinkFrequency());
        sourceConfig.setPreferredTuner(mPreferredTuner);
        trafficChannel.setSourceConfiguration(sourceConfig);
        trafficChannel.setDecodeConfiguration(getTrafficDecodeConfiguration(message));
        mAllocatedTrafficChannelMap.put(edacsChannel, trafficChannel);

        //Counted before the request: a start that no tuner can take is rejected while the request is posted, and the
        //rejection moves the call to no source.
        calls().tally(callKey, true, CallOutcome.RECORDED);
        getInterModuleEventBus().post(new ChannelStartProcessingRequest(trafficChannel, edacsChannel,
            identifierCollection, this));

        broadcast(grantEvent);
    }

    /**
     * Holds a call that is waiting for the traffic channel of the previous call on its working channel to stop.  A
     * call that was already waiting and is replaced by a call to another talkgroup never gets a traffic channel, so it
     * is counted as a call without a recorder.  It is counted under its own key, so that the outcome of the call that
     * still has the traffic channel is not replaced.
     */
    private void setPendingChannelGrant(VoiceChannelGrant message, IdentifierCollection identifierCollection,
                                        EDACSChannel edacsChannel)
    {
        PendingChannelGrant replaced = mPendingChannelGrantMap.put(edacsChannel,
            new PendingChannelGrant(message, identifierCollection, edacsChannel));

        if(replaced != null && !isSameTalkgroup(replaced.identifierCollection(), identifierCollection))
        {
            calls().tally(CallOutcomes.key(edacsChannel.getChannelNumber(), PENDING_CALL_TIMESLOT), true,
                CallOutcome.NO_RECORDER);
        }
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
            trafficChannel.setAliasListName(parentChannel.getAliasListName());
            trafficChannel.setSystem(parentChannel.getSystem());
            trafficChannel.setSite(parentChannel.getSite());
            trafficChannel.setDecodeConfiguration(decodeConfig);
            trafficChannel.setEventLogConfiguration(parentChannel.getEventLogConfiguration());
            trafficChannel.setRecordConfiguration(parentChannel.getRecordConfiguration());
            trafficChannelList.add(trafficChannel);
        }

        for(Channel trafficChannel: trafficChannelList)
        {
            offerAvailableTrafficChannel(trafficChannel);
        }

        mManagedTrafficChannels = Collections.unmodifiableList(trafficChannelList);
    }

    private Channel pollAvailableTrafficChannel()
    {
        Channel channel = mAvailableTrafficChannelQueue.poll();

        if(channel != null)
        {
            mAvailableTrafficChannelSet.remove(channel);
        }

        return channel;
    }

    private void offerAvailableTrafficChannel(Channel channel)
    {
        if(mAvailableTrafficChannelSet.add(channel))
        {
            mAvailableTrafficChannelQueue.add(channel);
        }
        else
        {
            mLog.debug("Ignoring duplicate EDACS traffic channel pool return: {}", channel);
        }
    }

    /**
     * Creates the decode configuration for the traffic channel of a call: analog or ProVoice.
     */
    private DecodeConfigEDACS getTrafficDecodeConfiguration(VoiceChannelGrant message)
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();

        if(mDecodeConfig != null)
        {
            config.setLcnFrequencies(mDecodeConfig.getLcnFrequencies());
            config.setVoiceMode(mDecodeConfig.resolveVoiceMode(message.isDigital()));
            config.setProVoiceVoiceMarker(mDecodeConfig.getProVoiceVoiceMarker());
        }
        else
        {
            config.setVoiceMode(message.isDigital() ? VoiceMode.PROVOICE : VoiceMode.ANALOG);
        }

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
        mLastGrantTimestampMap.clear();
        mLastGrantBroadcastTimestampMap.clear();
        mPendingChannelGrantMap.clear();
        mChannelDropMap.clear();
        mStaleCallSet.clear();
        mPendingTeardownSet.clear();
    }

    @Override
    public void start()
    {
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

        mAvailableTrafficChannelQueue.clear();
        mAvailableTrafficChannelSet.clear();
        List<Channel> channels = new ArrayList<>(mAllocatedTrafficChannelMap.values());

        for(Channel channel : channels)
        {
            mLog.debug("Stopping EDACS traffic channel: {}", channel);
            broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Ends the call event of each call that has not been updated within the stale call time, and stops the traffic
     * channel of each call that has not been updated within the teardown time.
     */
    private synchronized void checkStaleCalls()
    {
        long now = System.currentTimeMillis();

        for(Map.Entry<EDACSChannel, Long> entry : mLastGrantTimestampMap.entrySet())
        {
            EDACSChannel edacsChannel = entry.getKey();
            long lastGrantTimestamp = entry.getValue();
            long age = now - lastGrantTimestamp;

            if(age >= CALL_STALE_MS && mStaleCallSet.add(edacsChannel))
            {
                DecodeEvent event = mChannelGrantEventMap.get(edacsChannel);

                if(event != null)
                {
                    event.end(lastGrantTimestamp);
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
     * Finds the working channel and call event at the frequency.  A traffic channel reports its activity to this
     * manager by frequency, so that the control channel and the traffic channel share one call event.
     * @param frequency of the traffic channel
     * @return working channel and its call event, or null
     */
    private Map.Entry<EDACSChannel, DecodeEvent> getCall(long frequency)
    {
        for(Map.Entry<EDACSChannel, DecodeEvent> entry : mChannelGrantEventMap.entrySet())
        {
            if(entry.getKey().getDownlinkFrequency() == frequency)
            {
                return entry;
            }
        }

        return null;
    }

    /**
     * Updates the call event for a traffic channel that decoded voice.
     * @param frequency of the traffic channel
     * @param timestamp of the voice message
     */
    public synchronized void processTrafficVoice(long frequency, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(frequency);

        if(call != null)
        {
            call.getValue().update(timestamp);
            broadcastGrantUpdate(call.getKey(), call.getValue(), timestamp);
        }
    }

    /**
     * Marks the call event for a traffic channel as encrypted, once the traffic channel finds its voice encrypted.
     * @param frequency of the traffic channel
     */
    public synchronized void processTrafficEncrypted(long frequency)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(frequency);

        if(call != null)
        {
            DecodeEvent event = call.getValue();
            String details = event.getDetails();

            if(details == null || !details.startsWith(ENCRYPTED))
            {
                event.setDetails(details == null ? ENCRYPTED : ENCRYPTED + " - " + details);
                calls().tally(CallOutcomes.key(call.getKey().getChannelNumber(), 0), false, CallOutcome.ENCRYPTED);
            }
        }
    }

    /**
     * Ends the call event for a traffic channel when its voice stops.
     * @param frequency of the traffic channel
     * @param timestamp of the end of the voice
     */
    public synchronized void processTrafficCallEnd(long frequency, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(frequency);

        if(call != null)
        {
            call.getValue().end(timestamp);
            broadcast(call.getValue());
        }
    }

    /**
     * Ends the call event for a traffic channel when the site drops the channel, and remembers the drop so that the
     * updates still arriving from the control channel for that call are not taken for a new call.
     * @param frequency of the traffic channel
     * @param timestamp of the channel drop
     */
    public synchronized void processTrafficChannelDrop(long frequency, long timestamp)
    {
        Map.Entry<EDACSChannel, DecodeEvent> call = getCall(frequency);

        if(call != null)
        {
            DecodeEvent event = call.getValue();
            mChannelDropMap.put(call.getKey(), new ChannelDrop(getIdentifier(event.getIdentifierCollection(), Role.TO),
                getIdentifier(event.getIdentifierCollection(), Role.FROM), timestamp));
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
        long lastBroadcastTimestamp = mLastGrantBroadcastTimestampMap.getOrDefault(edacsChannel, 0L);

        if(timestamp - lastBroadcastTimestamp >= CALL_UPDATE_BROADCAST_INTERVAL_MS)
        {
            mLastGrantBroadcastTimestampMap.put(edacsChannel, timestamp);
            broadcast(event);
        }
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
        mLastGrantTimestampMap.remove(edacsChannel);
        mLastGrantBroadcastTimestampMap.remove(edacsChannel);
        mStaleCallSet.remove(edacsChannel);
        mPendingTeardownSet.remove(edacsChannel);
    }

    private static boolean isSameTalkgroup(IdentifierCollection collection1, IdentifierCollection collection2)
    {
        return Objects.equals(getIdentifier(collection1, Role.TO), getIdentifier(collection2, Role.TO));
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

            //Channel events for every channel arrive here, on the thread of whichever channel is starting or
            //stopping.  Only take the manager's lock for one of this manager's traffic channels: a thread that is
            //starting an unrelated channel must not wait for a lock that is held while this manager starts a call.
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
                    EDACSChannel toRemove = edacsChannelForChannel(channel);

                    if(toRemove != null)
                    {
                        PendingChannelGrant pendingGrant = mPendingChannelGrantMap.remove(toRemove);
                        clearCompletedChannelState(toRemove);
                        offerAvailableTrafficChannel(channel);

                        DecodeEvent event = mChannelGrantEventMap.remove(toRemove);

                        if(event != null)
                        {
                            event.end(System.currentTimeMillis());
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
                    EDACSChannel rejected = edacsChannelForChannel(channel);

                    if(rejected != null)
                    {
                        calls().rejected(CallOutcomes.key(rejected.getChannelNumber(), 0));
                        mAllocatedTrafficChannelMap.remove(rejected);
                        PendingChannelGrant pendingGrant = mPendingChannelGrantMap.remove(rejected);
                        offerAvailableTrafficChannel(channel);

                        //Leave the call event and its timestamps in place so that the updates that follow for
                        //this call update the event instead of creating another.  The stale call check ends
                        //the event.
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

        private EDACSChannel edacsChannelForChannel(Channel channel)
        {
            for(Map.Entry<EDACSChannel, Channel> entry : mAllocatedTrafficChannelMap.entrySet())
            {
                if(entry.getValue() == channel)
                {
                    return entry.getKey();
                }
            }

            return null;
        }
    }

    private record ChannelDrop(Identifier to, Identifier from, long timestamp)
    {
    }

    private record PendingChannelGrant(VoiceChannelGrant message, IdentifierCollection identifierCollection,
                                       EDACSChannel edacsChannel)
    {
    }
}
