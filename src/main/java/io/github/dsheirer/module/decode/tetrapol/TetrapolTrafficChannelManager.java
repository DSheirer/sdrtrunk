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

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.IChannelEventListener;
import io.github.dsheirer.controller.channel.IChannelEventProvider;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.health.CallOutcome;
import io.github.dsheirer.health.CallOutcomes;
import io.github.dsheirer.health.HealthRegistry;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.IDecodeEventProvider;
import io.github.dsheirer.module.decode.tetrapol.channel.TetrapolChannel;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TETRAPOL traffic channel manager.  Allocates a traffic channel from a pool for each voice channel assignment that a
 * control channel announces (D_GROUP_ACTIVATION for a group call, D_CALL_CONNECT for an individual call) and
 * reclaims the traffic channel when its processing stops.
 *
 * The traffic channel frequency comes from the user's channel map (the network doesn't broadcast the relationship of
 * CHANNEL_ID to frequency), and each traffic channel is started with the downlink scrambling code of its assignment,
 * so the traffic channel decoder doesn't have to detect it.
 */
public class TetrapolTrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TetrapolTrafficChannelManager.class);
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    /**
     * Gap in the repeated assignments of a call that ends the call's event
     */
    public static final long CALL_STALE_THRESHOLD_MS = 5000;

    private final Queue<Channel> mAvailableTrafficChannelQueue = new ConcurrentLinkedQueue<>();
    private final List<Channel> mManagedTrafficChannels;
    private final Map<TetrapolChannel,Channel> mAllocatedTrafficChannelMap = new ConcurrentHashMap<>();
    private final Map<TetrapolChannel,DecodeEvent> mChannelGrantEventMap = new ConcurrentHashMap<>();
    //Channels whose latest assignment is an encrypted call
    private final java.util.Set<TetrapolChannel> mEncryptedChannels = ConcurrentHashMap.newKeySet();
    //Traffic channels of replaced calls that return to the pool when their processing stops
    private final java.util.Set<Channel> mReplacedTrafficChannels = ConcurrentHashMap.newKeySet();
    private final java.util.Set<Channel> mDataTrafficChannels = ConcurrentHashMap.newKeySet();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private final Channel mParentChannel;
    private final DecodeConfigTetrapol mParentConfig;
    private final String mPreferredTuner;
    private Listener<ChannelEvent> mChannelEventListener;
    private Listener<IDecodeEvent> mDecodeEventListener;
    private CallOutcomes mCallOutcomes;

    /**
     * Constructs an instance
     * @param parentChannel (control channel) whose configuration the traffic channels inherit
     */
    public TetrapolTrafficChannelManager(Channel parentChannel)
    {
        mParentChannel = parentChannel;
        mParentConfig = parentChannel.getDecodeConfiguration() instanceof DecodeConfigTetrapol config ? config :
            new DecodeConfigTetrapol();
        mPreferredTuner = getPreferredTuner(parentChannel);
        mManagedTrafficChannels = createTrafficChannels(parentChannel, mParentConfig.getTrafficChannelPoolSize());
        mAvailableTrafficChannelQueue.addAll(mManagedTrafficChannels);
    }

    /**
     * Calls this control channel announced and what became of each, for node health reports, by channel ID.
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
     * Creates the pool of traffic channels.
     */
    private static List<Channel> createTrafficChannels(Channel parentChannel, int poolSize)
    {
        List<Channel> trafficChannels = new ArrayList<>();

        for(int x = 0; x < poolSize; x++)
        {
            Channel trafficChannel = new Channel("T-" + parentChannel.getName(), Channel.ChannelType.TRAFFIC);
            trafficChannel.setParentChannel(parentChannel);
            trafficChannel.setAliasListName(parentChannel.getAliasListName());
            trafficChannel.setSystem(parentChannel.getSystem());
            trafficChannel.setSite(parentChannel.getSite());
            trafficChannel.setDecodeConfiguration(parentChannel.getDecodeConfiguration());
            trafficChannel.setEventLogConfiguration(parentChannel.getEventLogConfiguration());
            trafficChannel.setRecordConfiguration(parentChannel.getRecordConfiguration());
            trafficChannels.add(trafficChannel);
        }

        return Collections.unmodifiableList(trafficChannels);
    }

    /**
     * Traffic channel decode configuration: the control channel's configuration with the assignment's downlink
     * scrambling code.
     */
    private DecodeConfigTetrapol getTrafficChannelConfig(TetrapolChannel channel)
    {
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        config.setBand(mParentConfig.getBand());
        config.setPolarity(mParentConfig.getPolarity());
        config.setChannelMap(mParentConfig.getChannelMap());
        config.setChannelSpacing(mParentConfig.getChannelSpacing());
        config.setReferenceChannelId(mParentConfig.getReferenceChannelId());
        config.setReferenceFrequency(mParentConfig.getReferenceFrequency());
        config.setTrafficChannelPoolSize(mParentConfig.getTrafficChannelPoolSize());
        config.setIgnoreDataCalls(mParentConfig.isIgnoreDataCalls());
        config.setScramblingCode(channel.getScramblingCode());
        return config;
    }

    /**
     * Processes a voice channel assignment from the control channel: allocates a traffic channel for a new call, or
     * updates the call's event while the control channel repeats the assignment.
     * @param channelId of the traffic channel
     * @param scramblingCode of the traffic channel downlink
     * @param encrypted call
     * @param identifiers of the call (talkgroup or called and calling radios)
     * @param timestamp of the assignment
     */
    public synchronized void processChannelGrant(int channelId, int scramblingCode, boolean encrypted,
                                                 IdentifierCollection identifiers, long timestamp)
    {
        TetrapolChannel channel = TetrapolChannel.create(channelId, scramblingCode, mParentConfig);

        if(encrypted)
        {
            mEncryptedChannels.add(channel);
        }
        else
        {
            mEncryptedChannels.remove(channel);
        }

        DecodeEvent event = mChannelGrantEventMap.get(channel);

        if(event != null && isStale(event, timestamp))
        {
            //The control channel stopped repeating the assignment, so the call ended: the event keeps the time of the
            //last repeat and the assignment starts a new call.  A traffic channel that is still processing the
            //channel stays allocated to it.
            mChannelGrantEventMap.remove(channel);
            event = null;
        }

        if(event != null)
        {
            if(isSameCall(identifiers, event.getIdentifierCollection()))
            {
                event.update(timestamp);

                //The control channel repeats the assignment during the call: retry a call that didn't get a traffic
                //channel, ie when the pool was empty
                if(!mAllocatedTrafficChannelMap.containsKey(channel) && channel.hasFrequency() &&
                    !isDoNotFollow(identifiers.getToIdentifier()) && allocate(channel, identifiers, false))
                {
                    event.setDetails("Traffic Channel Grant");
                }

                broadcast(event);
                return;
            }

            //A new call on the channel replaces the previous call: its traffic channel is disabled, and returns to the
            //pool when its processing stops, and the new call gets a traffic channel
            Channel previous = mAllocatedTrafficChannelMap.remove(channel);
            event.end(timestamp);
            broadcast(event);

            if(previous != null)
            {
                mReplacedTrafficChannels.add(previous);
                broadcast(new ChannelEvent(previous, ChannelEvent.Event.REQUEST_DISABLE));
            }
        }

        event = DecodeEvent.builder(encrypted ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP,
                timestamp)
            .channel(channel)
            .identifiers(identifiers)
            .protocol(io.github.dsheirer.protocol.Protocol.TETRAPOL)
            .details("Traffic Channel Grant")
            .build();
        mChannelGrantEventMap.put(channel, event);
        String callKey = getCallKey(channel);

        if(!channel.hasFrequency())
        {
            event.setDetails("No Frequency In Channel Map For Channel " + channelId);
            calls().tally(callKey, true, CallOutcome.NO_FREQUENCY);
        }
        else if(isDoNotFollow(identifiers.getToIdentifier()))
        {
            event.setDetails("Traffic Channel Grant - Do Not Follow");
            calls().tally(callKey, true, CallOutcome.IGNORED);
        }
        else if(!mAllocatedTrafficChannelMap.containsKey(channel))
        {
            if(!allocate(channel, identifiers, true))
            {
                event.setDetails(MAX_TRAFFIC_CHANNELS_EXCEEDED);
                calls().tally(callKey, true, CallOutcome.NO_RECORDER);
            }
        }

        broadcast(event);
    }

    /**
     * Indicates if the control channel's latest assignment of the channel is an encrypted call.  The traffic channel
     * doesn't signal the encryption itself.
     */
    public boolean isEncrypted(TetrapolChannel channel)
    {
        return mEncryptedChannels.contains(channel);
    }

    /**
     * Key of the call on the channel for the node health call counts: the channel frequency, or the channel ID when
     * the channel map doesn't have the frequency.
     */
    private static String getCallKey(TetrapolChannel channel)
    {
        return CallOutcomes.key(channel.hasFrequency() ? channel.getDownlinkFrequency() : channel.getChannelId(), 0);
    }

    /**
     * Allocates a traffic channel from the pool for the channel and requests that it starts processing.
     * @param newCall true for a call just announced, false for a retry of an announced call
     * @return true if a traffic channel was allocated, or false when the pool is empty
     */
    private boolean allocate(TetrapolChannel channel, IdentifierCollection identifiers, boolean newCall)
    {
        return start(channel, identifiers, false, () -> calls().tally(getCallKey(channel), newCall,
            CallOutcome.RECORDED));
    }

    /**
     * Processes a call update from a traffic channel that this manager started: updates the call event of the channel
     * grant with the identifiers that the traffic channel decoded (ie the talking party), so the control channel and
     * the traffic channel share one event per call.  A different talking party, or a call without a current grant
     * event, starts a new event.
     * @param channel of the traffic channel
     * @param identifiers of the call on the traffic channel
     * @param timestamp of the update
     */
    public synchronized void processTrafficCall(TetrapolChannel channel, IdentifierCollection identifiers,
                                                long timestamp)
    {
        DecodeEvent event = mChannelGrantEventMap.get(channel);
        Identifier talkingParty = getFromIdentifier(identifiers);

        if(event != null && (isStale(event, timestamp) || (talkingParty != null &&
            getFromIdentifier(event.getIdentifierCollection()) != null &&
            !talkingParty.equals(getFromIdentifier(event.getIdentifierCollection())))))
        {
            //A new transmission: the previous event keeps the time of its last update
            DecodeEvent next = DecodeEvent.builder(event.getEventType(), timestamp)
                .channel(channel)
                .identifiers(merge(event.getIdentifierCollection(), identifiers, true))
                .protocol(io.github.dsheirer.protocol.Protocol.TETRAPOL)
                .details(event.getDetails())
                .build();
            mChannelGrantEventMap.put(channel, next);
            broadcast(next);
            return;
        }

        if(event == null)
        {
            event = DecodeEvent.builder(isEncrypted(channel) ? DecodeEventType.CALL_GROUP_ENCRYPTED :
                    DecodeEventType.CALL_GROUP, timestamp)
                .channel(channel)
                .identifiers(merge(null, identifiers, false))
                .protocol(io.github.dsheirer.protocol.Protocol.TETRAPOL)
                .details("Traffic Channel Grant")
                .build();
            mChannelGrantEventMap.put(channel, event);
        }
        else
        {
            event.setIdentifierCollection(merge(event.getIdentifierCollection(), identifiers, false));
            event.update(timestamp);
        }

        broadcast(event);
    }

    /**
     * Processes the end of a transmission on a traffic channel: updates the call event of the channel grant, which
     * keeps the talking party.  The event ends when the control channel stops assigning the channel, or when the
     * traffic channel stops.
     */
    public synchronized void processTrafficCallEnd(TetrapolChannel channel, long timestamp)
    {
        DecodeEvent event = mChannelGrantEventMap.get(channel);

        if(event != null && !isStale(event, timestamp))
        {
            event.update(timestamp);
            broadcast(event);
        }
    }

    /**
     * Merges the user identifiers of the traffic channel into the identifiers of the call event.
     * @param event identifiers of the call event, or null
     * @param traffic identifiers of the traffic channel
     * @param newTransmission true to drop the talking party of the previous transmission
     */
    private static IdentifierCollection merge(IdentifierCollection event, IdentifierCollection traffic,
                                              boolean newTransmission)
    {
        MutableIdentifierCollection merged = new MutableIdentifierCollection(event != null ? event.getIdentifiers() :
            List.of());

        if(newTransmission)
        {
            merged.remove(IdentifierClass.USER, Role.FROM);
        }

        for(Identifier identifier : traffic.getIdentifiers(IdentifierClass.USER))
        {
            merged.update(identifier);
        }

        return merged.copyOf();
    }

    private static Identifier getFromIdentifier(IdentifierCollection collection)
    {
        List<Identifier> identifiers = collection != null ? collection.getIdentifiers(Role.FROM) : List.of();
        return identifiers.isEmpty() ? null : identifiers.getFirst();
    }

    /**
     * Processes a dedicated data channel that the control channel announces (D_DDCH_DESCRIPTION): starts a traffic
     * channel to decode it, unless data calls are ignored, the channel is already decoded, the channel map or plan
     * doesn't have its frequency, or the traffic channel pool is empty (the next announcement retries).  The traffic
     * channel stays while it decodes the data channel.  Data channels are not counted as calls.
     * @param channelId of the data channel
     * @param scramblingCode of the data channel downlink
     * @param timestamp of the announcement
     */
    public synchronized void processDataChannel(int channelId, int scramblingCode, long timestamp)
    {
        if(mParentConfig == null || mParentConfig.isIgnoreDataCalls())
        {
            return;
        }

        TetrapolChannel channel = TetrapolChannel.create(channelId, scramblingCode, mParentConfig);

        if(!channel.hasFrequency() || mAllocatedTrafficChannelMap.containsKey(channel) ||
            mChannelGrantEventMap.containsKey(channel))
        {
            return;
        }

        IdentifierCollection identifiers = new IdentifierCollection();

        if(start(channel, identifiers, true, () -> {}))
        {
            DecodeEvent event = DecodeEvent.builder(DecodeEventType.DATA_CALL, timestamp)
                .channel(channel)
                .identifiers(identifiers)
                .protocol(io.github.dsheirer.protocol.Protocol.TETRAPOL)
                .details("Dedicated Data Channel")
                .build();
            mChannelGrantEventMap.put(channel, event);
            broadcast(event);
        }
    }

    /**
     * Allocates a traffic channel from the pool for the channel and requests that it starts processing.
     * @param dataChannel true for a dedicated data channel
     * @param tally counts the call before the request: one no tuner can take is rejected while it's posted
     * @return true if a traffic channel was allocated, or false when the pool is empty
     */
    private boolean start(TetrapolChannel channel, IdentifierCollection identifiers, boolean dataChannel,
                          Runnable tally)
    {
        Channel trafficChannel = mAvailableTrafficChannelQueue.poll();

        if(trafficChannel == null)
        {
            return false;
        }

        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(channel.getDownlinkFrequency());
        sourceConfig.setPreferredTuner(mPreferredTuner);
        trafficChannel.setSourceConfiguration(sourceConfig);
        DecodeConfigTetrapol config = getTrafficChannelConfig(channel);
        config.setDataChannel(dataChannel);
        trafficChannel.setDecodeConfiguration(config);
        mAllocatedTrafficChannelMap.put(channel, trafficChannel);

        if(dataChannel)
        {
            mDataTrafficChannels.add(trafficChannel);
        }
        else
        {
            mDataTrafficChannels.remove(trafficChannel);
        }

        tally.run();

        if(hasInterModuleEventBus())
        {
            getInterModuleEventBus().post(new ChannelStartProcessingRequest(trafficChannel, channel, identifiers,
                this));
        }

        return true;
    }

    /**
     * Indicates if the call's event is stale: the control channel repeats the assignment of a group communication
     * while it lasts (several times a second), so a gap longer than the threshold means the call ended.  A timestamp
     * before the event's start (a recording that restarts) also ends the call.
     */
    private static boolean isStale(DecodeEvent event, long timestamp)
    {
        long last = Math.max(event.getTimeStart(), event.getTimeEnd());
        return timestamp < event.getTimeStart() || timestamp - last > CALL_STALE_THRESHOLD_MS;
    }

    /**
     * Compares the TO identifiers of the calls
     */
    private static boolean isSameCall(IdentifierCollection collection1, IdentifierCollection collection2)
    {
        return Objects.equals(getToIdentifier(collection1), getToIdentifier(collection2));
    }

    private static Identifier getToIdentifier(IdentifierCollection collection)
    {
        List<Identifier> identifiers = collection != null ? collection.getIdentifiers(Role.TO) : List.of();
        return identifiers.isEmpty() ? null : identifiers.getFirst();
    }

    /**
     * Downlink frequency of the channel ID from the control channel's channel map or channel plan.
     * @return frequency in Hertz, or 0 when not known
     */
    public long getDownlinkFrequency(int channelId)
    {
        return mParentConfig != null ? mParentConfig.getDownlinkFrequency(channelId) : 0;
    }

    /**
     * Number of traffic channels currently allocated (testing)
     */
    public int getAllocatedChannelCount()
    {
        return mAllocatedTrafficChannelMap.size();
    }

    /**
     * Disables a traffic channel allocated on the control channel's frequency, when the control channel moves to a
     * frequency that was a traffic channel.
     */
    @Override
    protected void processControlFrequencyUpdate(long previous, long current, Channel channel)
    {
        for(Map.Entry<TetrapolChannel,Channel> entry : mAllocatedTrafficChannelMap.entrySet())
        {
            if(entry.getKey().getDownlinkFrequency() == current)
            {
                broadcast(new ChannelEvent(entry.getValue(), ChannelEvent.Event.REQUEST_DISABLE));
            }
        }
    }

    private void broadcast(DecodeEvent decodeEvent)
    {
        if(mDecodeEventListener != null)
        {
            mDecodeEventListener.receive(decodeEvent);
        }
    }

    private void broadcast(ChannelEvent channelEvent)
    {
        if(mChannelEventListener != null)
        {
            mChannelEventListener.receive(channelEvent);
        }
    }

    @Override
    public Listener<ChannelEvent> getChannelEventListener()
    {
        return mTrafficChannelTeardownMonitor;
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
    public void addDecodeEventListener(Listener<IDecodeEvent> listener)
    {
        mDecodeEventListener = listener;
    }

    @Override
    public void removeDecodeEventListener(Listener<IDecodeEvent> listener)
    {
        mDecodeEventListener = null;
    }

    @Override
    public void reset()
    {
    }

    @Override
    public void start()
    {
    }

    @Override
    public void stop()
    {
        mAvailableTrafficChannelQueue.clear();

        for(Channel channel : new ArrayList<>(mAllocatedTrafficChannelMap.values()))
        {
            LOGGER.debug("Stopping traffic channel: " + channel);
            broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Monitors the channel events of the managed traffic channels to reclaim a traffic channel when its processing
     * stops or its start is rejected.
     */
    public class TrafficChannelTeardownMonitor implements Listener<ChannelEvent>
    {
        @Override
        public synchronized void receive(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            if(!channel.isTrafficChannel() || !mManagedTrafficChannels.contains(channel))
            {
                return;
            }

            //A replaced call's traffic channel only returns to the pool
            if((channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP ||
                channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED) &&
                mReplacedTrafficChannels.remove(channel))
            {
                if(!mAvailableTrafficChannelQueue.contains(channel))
                {
                    mAvailableTrafficChannelQueue.add(channel);
                }

                return;
            }

            switch(channelEvent.getEvent())
            {
                case NOTIFICATION_PROCESSING_STOP ->
                {
                    TetrapolChannel stopped = getTetrapolChannel(channel);

                    if(stopped != null)
                    {
                        if(!mDataTrafficChannels.remove(channel))
                        {
                            calls().forget(stopped.getDownlinkFrequency());
                        }
                        release(stopped, channel);
                        DecodeEvent event = mChannelGrantEventMap.remove(stopped);

                        if(event != null)
                        {
                            event.end(System.currentTimeMillis());
                            broadcast(event);
                        }
                    }
                }
                case NOTIFICATION_PROCESSING_START_REJECTED ->
                {
                    TetrapolChannel rejected = getTetrapolChannel(channel);

                    if(rejected != null)
                    {
                        if(!mDataTrafficChannels.remove(channel))
                        {
                            calls().rejected(getCallKey(rejected));
                        }
                        release(rejected, channel);
                        DecodeEvent event = mChannelGrantEventMap.remove(rejected);

                        if(event != null)
                        {
                            String reason = channelEvent.getDescription() != null ? channelEvent.getDescription() :
                                CHANNEL_START_REJECTED;
                            event.setDetails(reason + " - " + event.getDetails());
                            broadcast(event);
                        }
                    }
                }
                default ->
                {
                    //No action
                }
            }
        }

        private void release(TetrapolChannel tetrapolChannel, Channel channel)
        {
            mAllocatedTrafficChannelMap.remove(tetrapolChannel);

            if(!mAvailableTrafficChannelQueue.contains(channel))
            {
                mAvailableTrafficChannelQueue.add(channel);
            }
        }

        private TetrapolChannel getTetrapolChannel(Channel channel)
        {
            for(Map.Entry<TetrapolChannel,Channel> entry : mAllocatedTrafficChannelMap.entrySet())
            {
                if(entry.getValue() == channel)
                {
                    return entry.getKey();
                }
            }

            return null;
        }
    }
}
