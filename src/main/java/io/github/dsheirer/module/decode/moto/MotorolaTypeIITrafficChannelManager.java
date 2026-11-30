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

package io.github.dsheirer.module.decode.moto;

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
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.IDecodeEventProvider;
import io.github.dsheirer.module.decode.moto.channel.MotorolaTypeIIChannel;
import io.github.dsheirer.module.decode.moto.message.ChannelGrant;
import io.github.dsheirer.module.decode.moto.message.GroupUpdate;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.protocol.Protocol;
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

/**
 * Traffic channel manager for Motorola Type II.  Starts a traffic channel for each analog voice channel grant, from
 * a pool, and keeps one call event for each call.  Modeled on MPT1327TrafficChannelManager.
 */
public class MotorolaTypeIITrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    public static final String DIGITAL_VOICE_NOT_SUPPORTED = "DIGITAL VOICE NOT SUPPORTED";
    private static final long STALE_EVENT_THRESHOLD_MS = 3000; //Same as ChannelEventTracker

    private final Queue<Channel> mAvailableTrafficChannelQueue = new ConcurrentLinkedQueue<>();
    private final Map<MotorolaTypeIIChannel,Channel> mAllocatedTrafficChannelMap = new ConcurrentHashMap<>();
    private final Map<MotorolaTypeIIChannel,DecodeEvent> mChannelGrantEventMap = new ConcurrentHashMap<>();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private final Channel mParentChannel;
    private final String mPreferredTuner;
    private List<Channel> mManagedTrafficChannels;
    private Listener<ChannelEvent> mChannelEventListener;
    private Listener<IDecodeEvent> mDecodeEventListener;
    private CallOutcomes mCallOutcomes;

    /**
     * Constructs an instance
     * @param parentChannel that is the control channel
     * @param decodeConfig for the traffic channels
     */
    public MotorolaTypeIITrafficChannelManager(Channel parentChannel, DecodeConfigMotorolaTypeII decodeConfig)
    {
        mParentChannel = parentChannel;
        mPreferredTuner = getPreferredTuner(parentChannel);
        createTrafficChannels(parentChannel, decodeConfig);
        calls(); //This control channel's calls are counted (node health reports)
    }

    /**
     * Calls this control channel announced and what became of each, for node health reports, by traffic channel
     * number.  A call is what this manager makes a channel grant event for.
     */
    private CallOutcomes calls()
    {
        if(mCallOutcomes == null)
        {
            mCallOutcomes = new CallOutcomes(HealthRegistry.getInstance().calls(mParentChannel));
        }

        return mCallOutcomes;
    }

    @Override
    protected void processControlFrequencyUpdate(long previous, long current, Channel channel)
    {
        //A traffic channel on the frequency that is now the control channel has ended
        for(Map.Entry<MotorolaTypeIIChannel,Channel> entry : mAllocatedTrafficChannelMap.entrySet())
        {
            if(entry.getKey().getDownlinkFrequency() == current)
            {
                broadcast(new ChannelEvent(entry.getValue(), ChannelEvent.Event.REQUEST_DISABLE));
                break;
            }
        }
    }

    /**
     * Processes a voice channel grant.  Starts a traffic channel for a clear analog call, and reports an encrypted or
     * digital call without following it.
     * @param message that grants the channel
     * @param identifierCollection for the call
     * @param channel that is granted
     */
    public void processChannelGrant(ChannelGrant message, IdentifierCollection identifierCollection,
                                    MotorolaTypeIIChannel channel)
    {
        DecodeEvent existingEvent = getEventRemoveIfStale(channel, message.getTimestamp());

        if(existingEvent != null)
        {
            //A call that changes between clear and encrypted keeps its talkgroup, so that change is checked as well
            if(isSameTalkgroup(identifierCollection, existingEvent.getIdentifierCollection()) &&
                message.isEncrypted() == (existingEvent.getEventType() == DecodeEventType.CALL_GROUP_ENCRYPTED))
            {
                existingEvent.update(message.getTimestamp());
                broadcast(existingEvent);
                return;
            }
            else if(mAllocatedTrafficChannelMap.containsKey(channel))
            {
                Channel trafficChannel = mAllocatedTrafficChannelMap.get(channel);
                broadcast(new ChannelEvent(trafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
            }
        }

        String callOptions = message.getCallOptions();
        DecodeEvent grantEvent = DecodeEvent.builder(message.isEncrypted() ? DecodeEventType.CALL_GROUP_ENCRYPTED :
                DecodeEventType.CALL, message.getTimestamp())
            .channel(channel)
            .details(callOptions.isEmpty() ? "Traffic Channel Grant" : "Traffic Channel Grant " + callOptions)
            .identifiers(identifierCollection)
            .protocol(Protocol.MOTOROLA_TYPE_II)
            .build();

        mChannelGrantEventMap.put(channel, grantEvent);
        String callKey = CallOutcomes.key(channel.getChannelNumber(), 0);

        //Encrypted (SECURENET) voice is a 12 kbit/s digital signal that the analog decoder would play as noise, so
        //the call is reported and not followed.
        if(message.isEncrypted())
        {
            grantEvent.setDetails(callOptions);
            calls().tally(callKey, true, CallOutcome.ENCRYPTED);
            broadcast(grantEvent);
            return;
        }

        //Analog voice only.  Digital voice is not decoded and the analog decoder would play it as noise, so a digital
        //call is reported and not followed.  To add it, start a traffic channel here for the digital grant and have
        //DecoderFactory.processMotorolaTypeII build the P25 Phase 1 decoder, decoder state and JMBE audio module
        //for that channel in place of the NBFM ones.  Untested: needs a recording of a digital call to work from.
        if(message.isDigital())
        {
            grantEvent.setDetails(DIGITAL_VOICE_NOT_SUPPORTED);
            calls().tally(callKey, true, CallOutcome.IGNORED);
            broadcast(grantEvent);
            return;
        }

        if(channel.getDownlinkFrequency() == 0)
        {
            grantEvent.setDetails("Invalid Bandplan - No Frequency For Channel " + channel.getChannelNumber());
            calls().tally(callKey, true, CallOutcome.NO_FREQUENCY);
            broadcast(grantEvent);
            return;
        }

        Channel trafficChannel = mAvailableTrafficChannelQueue.poll();

        if(trafficChannel == null)
        {
            grantEvent.setDetails(MAX_TRAFFIC_CHANNELS_EXCEEDED);
            calls().tally(callKey, true, CallOutcome.NO_RECORDER);
            broadcast(grantEvent);
            return;
        }

        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(channel.getDownlinkFrequency());
        sourceConfig.setPreferredTuner(mPreferredTuner);
        trafficChannel.setSourceConfiguration(sourceConfig);
        mAllocatedTrafficChannelMap.put(channel, trafficChannel);

        //Counted before the request: one no tuner can take is rejected while it is posted, and the rejection moves
        //the call to noSource.
        calls().tally(callKey, true, CallOutcome.RECORDED);
        getInterModuleEventBus().post(new ChannelStartProcessingRequest(trafficChannel, channel,
            identifierCollection, this));

        broadcast(grantEvent);
    }

    /**
     * Processes a group call update, which keeps the event of a call that is in progress current.
     * @param message for the call
     * @param channel of the call
     */
    public void processGroupUpdate(GroupUpdate message, MotorolaTypeIIChannel channel)
    {
        DecodeEvent existingEvent = getEventRemoveIfStale(channel, message.getTimestamp());

        if(existingEvent != null)
        {
            existingEvent.update(message.getTimestamp());
            broadcast(existingEvent);
        }
    }

    /**
     * Retrieves the grant event for the channel, removing it when it is stale relative to the timestamp, the same as
     * P25TrafficChannelManager.getTrackerRemoveIfStale().  Only events without an allocated traffic channel (e.g. the
     * start was rejected) are checked, since the event of an allocated channel is ended when the channel stops.
     */
    private DecodeEvent getEventRemoveIfStale(MotorolaTypeIIChannel channel, long timestamp)
    {
        DecodeEvent event = mChannelGrantEventMap.get(channel);

        if(event != null && !mAllocatedTrafficChannelMap.containsKey(channel))
        {
            long lastUpdate = event.getTimeEnd() > 0 ? event.getTimeEnd() : event.getTimeStart();

            if(timestamp - lastUpdate > STALE_EVENT_THRESHOLD_MS)
            {
                mChannelGrantEventMap.remove(channel);
                event = null;
            }
        }

        return event;
    }

    /**
     * Creates the pool of traffic channels.
     */
    private void createTrafficChannels(Channel parentChannel, DecodeConfigMotorolaTypeII decodeConfig)
    {
        List<Channel> trafficChannelList = new ArrayList<>();

        for(int x = 0; x < decodeConfig.getTrafficChannelPoolSize(); x++)
        {
            Channel trafficChannel = new Channel("T-" + parentChannel.getName(), Channel.ChannelType.TRAFFIC);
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
     * Broadcasts the decode event to the registered listener.
     */
    public void broadcast(DecodeEvent decodeEvent)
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
            broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Indicates if the two calls are to the same talkgroup or radio.
     */
    private static boolean isSameTalkgroup(IdentifierCollection collection1, IdentifierCollection collection2)
    {
        return Objects.equals(getToIdentifier(collection1), getToIdentifier(collection2));
    }

    private static Identifier getToIdentifier(IdentifierCollection collection)
    {
        List<Identifier> identifiers = collection.getIdentifiers(Role.TO);
        return identifiers.isEmpty() ? null : identifiers.get(0);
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
     * Monitors the traffic channels and returns each to the pool when it stops or when its start is rejected.
     */
    public class TrafficChannelTeardownMonitor implements Listener<ChannelEvent>
    {
        @Override
        public synchronized void receive(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            if(channel.isTrafficChannel() && mManagedTrafficChannels.contains(channel))
            {
                switch(channelEvent.getEvent())
                {
                    case NOTIFICATION_PROCESSING_STOP:
                        MotorolaTypeIIChannel stopped = getChannel(channel);

                        if(stopped != null)
                        {
                            mAllocatedTrafficChannelMap.remove(stopped);
                            mAvailableTrafficChannelQueue.add(channel);
                            DecodeEvent event = mChannelGrantEventMap.remove(stopped);

                            if(event != null)
                            {
                                event.end(System.currentTimeMillis());
                                broadcast(event);
                            }
                        }
                        break;
                    case NOTIFICATION_PROCESSING_START_REJECTED:
                        MotorolaTypeIIChannel rejected = getChannel(channel);

                        if(rejected != null)
                        {
                            calls().rejected(CallOutcomes.key(rejected.getChannelNumber(), 0));
                            mAllocatedTrafficChannelMap.remove(rejected);
                            mAvailableTrafficChannelQueue.add(channel);

                            //Leave the event in place (as P25TrafficChannelManager does) so repeated grants for
                            //this call update the event instead of recreating it and requesting another channel.
                            DecodeEvent event = mChannelGrantEventMap.get(rejected);

                            if(event != null)
                            {
                                event.setDetails((channelEvent.getDescription() != null ?
                                    channelEvent.getDescription() : CHANNEL_START_REJECTED) + " - " + event.getDetails());
                                broadcast(event);
                            }
                        }
                        break;
                    default:
                        break;
                }
            }
        }

        /**
         * Finds the Motorola Type II channel that the traffic channel is allocated to.
         */
        private MotorolaTypeIIChannel getChannel(Channel channel)
        {
            for(Map.Entry<MotorolaTypeIIChannel,Channel> entry : mAllocatedTrafficChannelMap.entrySet())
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
