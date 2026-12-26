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

import io.github.dsheirer.channel.state.SingleChannelState;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.IChannelEventListener;
import io.github.dsheirer.controller.channel.IChannelEventProvider;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.module.decode.event.ChannelEventTracker;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.IDecodeEventProvider;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.LinkedTransferQueue;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Follows TETRA calls that the control channel allocates to another radio frequency carrier of the cell.  A traffic
 * channel decodes all four timeslots of a carrier, so one traffic channel follows every call on its carrier.  The call
 * events of the traffic carriers are tracked per carrier and timeslot: the control channel's channel allocation creates
 * the event and the traffic channel updates it with the duration of the call.
 *
 * The control channel and its traffic channels share the network state, so that a traffic channel can identify the
 * call on each timeslot from the traffic usage marker that the control channel assigned to the call.
 */
public class TetraTrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TetraTrafficChannelManager.class);
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    private final Channel mParentChannel;
    private final TetraNetworkState mNetworkState = new TetraNetworkState();
    private final Lock mLock = new ReentrantLock();
    private final Map<Long,Channel> mAllocatedTrafficChannelMap = new HashMap<>();
    private final Map<TrafficTimeslot,TetraChannelEventTracker> mEventTrackerMap = new HashMap<>();
    private final Queue<Channel> mAvailableTrafficChannelQueue = new LinkedTransferQueue<>();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private final List<Identifier> mChannelIdentifiers;
    private List<Channel> mManagedTrafficChannels = Collections.emptyList();
    private Listener<IDecodeEvent> mDecodeEventListener;
    private Listener<ChannelEvent> mChannelEventListener;
    private boolean mIgnoreDataCalls;
    private boolean mIgnoreEncryptedCalls;

    /**
     * Constructs an instance
     * @param parentChannel configuration for the control channel
     */
    public TetraTrafficChannelManager(Channel parentChannel)
    {
        mParentChannel = parentChannel;

        if(parentChannel.getDecodeConfiguration() instanceof DecodeConfigTetra config)
        {
            mIgnoreDataCalls = config.isIgnoreDataCalls();
            mIgnoreEncryptedCalls = config.isIgnoreEncryptedCalls();
            createTrafficChannels(config);
        }

        mChannelIdentifiers = new ArrayList<>(SingleChannelState.createChannelIdentifiers(parentChannel));
    }

    /**
     * Network state that the control channel shares with its traffic channels
     */
    public TetraNetworkState getNetworkState()
    {
        return mNetworkState;
    }

    /**
     * Creates the pool of traffic channels
     */
    private void createTrafficChannels(DecodeConfigTetra config)
    {
        List<Channel> trafficChannels = new ArrayList<>();

        for(int x = 0; x < config.getTrafficChannelPoolSize(); x++)
        {
            Channel trafficChannel = new Channel("T-" + mParentChannel.getName(), Channel.ChannelType.TRAFFIC);
            trafficChannel.setParentChannel(mParentChannel);
            trafficChannel.setAliasListName(mParentChannel.getAliasListName());
            trafficChannel.setSystem(mParentChannel.getSystem());
            trafficChannel.setSite(mParentChannel.getSite());
            trafficChannel.setDecodeConfiguration(config);
            trafficChannel.setEventLogConfiguration(mParentChannel.getEventLogConfiguration());
            trafficChannel.setRecordConfiguration(mParentChannel.getRecordConfiguration());
            trafficChannels.add(trafficChannel);
        }

        mAvailableTrafficChannelQueue.addAll(trafficChannels);
        mManagedTrafficChannels = Collections.unmodifiableList(trafficChannels);
    }

    /**
     * Identifier collection for a call event: the call identifiers and the control channel's configuration identifiers
     */
    private MutableIdentifierCollection getIdentifierCollection(List<Identifier> identifiers, int timeslot)
    {
        List<Identifier> merged = new ArrayList<>(identifiers);
        merged.addAll(mChannelIdentifiers);
        return new MutableIdentifierCollection(merged, timeslot);
    }

    /**
     * Processes a channel allocation that directs a call to a timeslot of another carrier: creates or updates the
     * call event and starts a traffic channel for the carrier when there isn't one yet.
     *
     * @param channel carrier that the call is allocated to
     * @param timeslot of the carrier (1-4)
     * @param call that is allocated
     * @param identifiers for the call
     * @param details for the call event
     * @param timestamp of the channel allocation
     */
    public void processChannelGrant(TetraChannel channel, int timeslot, TetraCall call, List<Identifier> identifiers,
                                    String details, long timestamp)
    {
        if(channel == null || !channel.isValid())
        {
            return;
        }

        mLock.lock();

        try
        {
            TrafficTimeslot key = new TrafficTimeslot(channel.getDownlinkFrequency(), timeslot);
            TetraChannelEventTracker tracker = getTracker(key, timestamp);
            MutableIdentifierCollection ic = getIdentifierCollection(identifiers, timeslot);

            if(tracker != null && !tracker.isComplete() && tracker.isSameCall(call, ic))
            {
                tracker.updateIdentifiers(ic);
                tracker.getEvent().setDecodeEventType(call.getDecodeEventType());
                tracker.updateDurationControl(timestamp);
            }
            else
            {
                tracker = createTracker(key, channel, call, ic, details, timestamp);
            }

            if(mIgnoreEncryptedCalls && call.isEncrypted())
            {
                tracker.prefixDetails("IGNORED ENCRYPTED");
            }
            else if(mIgnoreDataCalls && !call.isSpeech())
            {
                tracker.prefixDetails("IGNORED DATA");
            }
            else if(!tracker.isTrafficChannelAllocated())
            {
                if(mAllocatedTrafficChannelMap.containsKey(channel.getDownlinkFrequency()))
                {
                    //The traffic channel that follows the carrier follows each of its timeslots
                    tracker.setTrafficChannelAllocated(true);
                }
                else if(channel.getDownlinkFrequency() != getCurrentControlFrequency())
                {
                    Channel traffic = mAvailableTrafficChannelQueue.poll();

                    if(traffic != null)
                    {
                        requestTrafficChannelStart(traffic, channel, ic, tracker, timestamp);
                    }
                    else
                    {
                        tracker.addDetails(MAX_TRAFFIC_CHANNELS_EXCEEDED);
                    }
                }
            }

            broadcast(tracker.getEvent());
        }
        finally
        {
            mLock.unlock();
        }
    }

    /**
     * Processes traffic of a call on a traffic channel: updates the duration of the call event, or creates the event
     * when the control channel's channel allocation wasn't received.
     *
     * @param channel carrier of the traffic channel
     * @param timeslot of the call
     * @param call on the timeslot
     * @param identifiers for the call
     * @param timestamp of the traffic
     */
    public void processTrafficCall(TetraChannel channel, int timeslot, TetraCall call, List<Identifier> identifiers,
                                   long timestamp)
    {
        if(channel == null)
        {
            return;
        }

        mLock.lock();

        try
        {
            TrafficTimeslot key = new TrafficTimeslot(channel.getDownlinkFrequency(), timeslot);
            TetraChannelEventTracker tracker = getTracker(key, timestamp);
            MutableIdentifierCollection ic = getIdentifierCollection(identifiers, timeslot);

            if(tracker != null && (tracker.isComplete() || !tracker.isSameCall(call, ic)))
            {
                if(tracker.completeTraffic(timestamp))
                {
                    broadcast(tracker.getEvent());
                }

                tracker = null;
            }

            if(tracker == null)
            {
                tracker = createTracker(key, channel, call, ic, "TRAFFIC", timestamp);
                tracker.setTrafficChannelAllocated(true);
            }
            else
            {
                tracker.updateIdentifiers(ic);
                tracker.getEvent().setDecodeEventType(call.getDecodeEventType());
            }

            tracker.updateDurationTraffic(timestamp);
            broadcast(tracker.getEvent());
        }
        finally
        {
            mLock.unlock();
        }
    }

    /**
     * Ends the call event on the timeslot of a traffic carrier
     * @param channel carrier
     * @param timeslot of the call
     * @param timestamp of the end of the call
     */
    public void processEndCall(TetraChannel channel, int timeslot, long timestamp)
    {
        if(channel == null)
        {
            return;
        }

        mLock.lock();

        try
        {
            TetraChannelEventTracker tracker = mEventTrackerMap.get(new TrafficTimeslot(channel.getDownlinkFrequency(),
                timeslot));

            if(tracker != null && tracker.completeTraffic(timestamp))
            {
                broadcast(tracker.getEvent());
            }
        }
        finally
        {
            mLock.unlock();
        }
    }

    /**
     * Ends the call event of a call that was allocated to a traffic carrier, when the call is released
     * @param call that is released
     * @param timestamp of the release
     */
    public void processRelease(TetraCall call, long timestamp)
    {
        TetraChannel channel = call.getTrafficChannel();

        if(channel == null)
        {
            return;
        }

        mLock.lock();

        try
        {
            TetraChannelEventTracker tracker = mEventTrackerMap.get(new TrafficTimeslot(channel.getDownlinkFrequency(),
                call.getTrafficTimeslot()));

            if(tracker != null && tracker.getCall() == call && tracker.completeTraffic(timestamp))
            {
                broadcast(tracker.getEvent());
            }
        }
        finally
        {
            mLock.unlock();
        }
    }

    /**
     * Tracker for the carrier timeslot, or null when there is none or it's stale
     */
    private TetraChannelEventTracker getTracker(TrafficTimeslot key, long timestamp)
    {
        TetraChannelEventTracker tracker = mEventTrackerMap.get(key);

        if(tracker != null && tracker.isStale(timestamp))
        {
            mEventTrackerMap.remove(key);
            return null;
        }

        return tracker;
    }

    private TetraChannelEventTracker createTracker(TrafficTimeslot key, TetraChannel channel, TetraCall call,
                                                   MutableIdentifierCollection ic, String details, long timestamp)
    {
        DecodeEvent event = DecodeEvent.builder(call.getDecodeEventType(), timestamp)
            .protocol(Protocol.TETRA)
            .timeslot(key.timeslot())
            .channel(channel)
            .identifiers(ic)
            .details(details + " TIMESLOT:" + key.timeslot())
            .build();
        TetraChannelEventTracker tracker = new TetraChannelEventTracker(event, call);
        mEventTrackerMap.put(key, tracker);
        return tracker;
    }

    /**
     * Sends a channel start request for the carrier.  The calling method must hold the lock.
     */
    private void requestTrafficChannelStart(Channel trafficChannel, TetraChannel channel, MutableIdentifierCollection ic,
                                            TetraChannelEventTracker tracker, long timestamp)
    {
        if(getInterModuleEventBus() != null)
        {
            SourceConfigTuner sourceConfig = new SourceConfigTuner();
            sourceConfig.setFrequency(channel.getDownlinkFrequency());
            sourceConfig.setPreferredTuner(getPreferredTuner(mParentChannel));
            trafficChannel.setSourceConfiguration(sourceConfig);
            mAllocatedTrafficChannelMap.put(channel.getDownlinkFrequency(), trafficChannel);
            ChannelStartProcessingRequest request = new ChannelStartProcessingRequest(trafficChannel, channel, ic, this);
            request.setStartTimestamp(timestamp);
            getInterModuleEventBus().post(request);
            tracker.setTrafficChannelAllocated(true);
        }
        else
        {
            mAvailableTrafficChannelQueue.add(trafficChannel);
        }
    }

    private void broadcast(DecodeEvent event)
    {
        if(mDecodeEventListener != null)
        {
            mDecodeEventListener.receive(event);
        }
    }

    private void broadcast(ChannelEvent event)
    {
        if(mChannelEventListener != null)
        {
            mChannelEventListener.receive(event);
        }
    }

    /**
     * Stops a traffic channel that follows the carrier that is now the control channel
     */
    @Override
    protected void processControlFrequencyUpdate(long previous, long current, Channel channel)
    {
        mLock.lock();

        try
        {
            Channel traffic = mAllocatedTrafficChannelMap.get(current);

            if(traffic != null)
            {
                broadcast(new ChannelEvent(traffic, ChannelEvent.Event.REQUEST_DISABLE));
            }
        }
        finally
        {
            mLock.unlock();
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
        mLock.lock();

        try
        {
            mAvailableTrafficChannelQueue.clear();

            for(Channel channel: new ArrayList<>(mAllocatedTrafficChannelMap.values()))
            {
                LOGGER.info("Stopping TETRA traffic channel: " + channel);
                broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
            }
        }
        finally
        {
            mLock.unlock();
        }
    }

    /**
     * Carrier timeslot of a call event
     * @param frequency of the carrier
     * @param timeslot of the carrier (1-4)
     */
    private record TrafficTimeslot(long frequency, int timeslot)
    {
    }

    /**
     * Call event of a timeslot of a traffic carrier
     */
    private static class TetraChannelEventTracker extends ChannelEventTracker<DecodeEvent>
    {
        private final TetraCall mCall;
        private boolean mTrafficChannelAllocated;

        TetraChannelEventTracker(DecodeEvent event, TetraCall call)
        {
            super(event);
            mCall = call;
        }

        TetraCall getCall()
        {
            return mCall;
        }

        boolean isTrafficChannelAllocated()
        {
            return mTrafficChannelAllocated;
        }

        void setTrafficChannelAllocated(boolean allocated)
        {
            mTrafficChannelAllocated = allocated;
        }

        /**
         * Indicates if the call is the tracked call: the same call, or a call with the same called party and talker
         * where they're known.  The traffic channel may not know the called party of a call that it didn't see the
         * set-up of.
         */
        boolean isSameCall(TetraCall call, MutableIdentifierCollection ic)
        {
            if(call == mCall)
            {
                return true;
            }

            Identifier to = getEvent().getIdentifierCollection().getToIdentifier();
            Identifier nextTo = ic.getToIdentifier();

            if(to != null && nextTo != null && !to.equals(nextTo))
            {
                return false;
            }

            Identifier from = getEvent().getIdentifierCollection().getFromIdentifier();
            Identifier nextFrom = ic.getFromIdentifier();
            return from == null || nextFrom == null || from.equals(nextFrom);
        }

        /**
         * Adds the call identifiers that the event doesn't have yet
         */
        void updateIdentifiers(MutableIdentifierCollection ic)
        {
            if(getEvent().getIdentifierCollection().getToIdentifier() == null && ic.getToIdentifier() != null)
            {
                addIdentifierIfMissing(ic.getToIdentifier());
            }

            if(getEvent().getIdentifierCollection().getFromIdentifier() == null && ic.getFromIdentifier() != null)
            {
                addIdentifierIfMissing(ic.getFromIdentifier());
            }
        }
    }

    /**
     * Monitors channel events to return stopped and rejected traffic channels to the pool
     */
    public class TrafficChannelTeardownMonitor implements Listener<ChannelEvent>
    {
        @Override
        public void receive(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            if(!mManagedTrafficChannels.contains(channel))
            {
                return;
            }

            mLock.lock();

            try
            {
                switch(channelEvent.getEvent())
                {
                    case NOTIFICATION_PROCESSING_STOP -> release(channel);
                    case NOTIFICATION_PROCESSING_START_REJECTED ->
                    {
                        Long frequency = release(channel);

                        if(frequency != null)
                        {
                            //Leave the trackers in place so that the next allocation of the call doesn't retry
                            mEventTrackerMap.forEach((key, tracker) ->
                            {
                                if(key.frequency() == frequency && !tracker.isComplete())
                                {
                                    tracker.addDetails(CHANNEL_START_REJECTED + " " + channelEvent.getDescription());
                                    broadcast(tracker.getEvent());
                                }
                            });
                        }
                    }
                    default ->
                    {
                    }
                }
            }
            finally
            {
                mLock.unlock();
            }
        }

        /**
         * Removes the traffic channel allocation and returns the channel to the pool
         * @return frequency of the carrier that the channel followed, or null
         */
        private Long release(Channel channel)
        {
            Long frequency = mAllocatedTrafficChannelMap.entrySet().stream()
                .filter(entry -> entry.getValue() == channel)
                .map(Map.Entry::getKey)
                .findFirst().orElse(null);

            if(frequency != null)
            {
                mAllocatedTrafficChannelMap.remove(frequency);
                mAvailableTrafficChannelQueue.add(channel);

                //Calls that are still allocated to the carrier can start a new traffic channel
                mEventTrackerMap.forEach((key, tracker) ->
                {
                    if(key.frequency() == frequency)
                    {
                        tracker.setTrafficChannelAllocated(false);
                    }
                });
            }

            return frequency;
        }
    }
}
