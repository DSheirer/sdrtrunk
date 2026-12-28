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
import io.github.dsheirer.module.decode.moto.message.GroupGrant;
import io.github.dsheirer.module.decode.moto.message.GroupUpdate;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Traffic channel manager for Motorola Type II.  Starts a traffic channel for each analog voice channel grant, from
 * a pool, and keeps one call event for each call.  Modeled on MPT1327TrafficChannelManager.
 *
 * The calls are changed by the control channel, as it decodes grants and updates, and by the traffic channels, as
 * each stops.  Those are different threads, so every method that reads or changes the calls is synchronized on this
 * manager.
 */
public class MotorolaTypeIITrafficChannelManager extends TrafficChannelManager implements IDecodeEventProvider,
    IChannelEventListener, IChannelEventProvider
{
    public static final String CHANNEL_START_REJECTED = "CHANNEL START REJECTED";
    public static final String MAX_TRAFFIC_CHANNELS_EXCEEDED = "MAX TRAFFIC CHANNELS EXCEEDED";
    private static final String TRAFFIC_CHANNEL_GRANT = "Traffic Channel Grant";
    private static final String GROUP_UPDATE = "Group Update";
    private static final long STALE_EVENT_THRESHOLD_MS = 3000; //Same as ChannelEventTracker

    private final Queue<Channel> mAvailableTrafficChannelQueue = new ConcurrentLinkedQueue<>();
    private final Map<MotorolaTypeIIChannel,Channel> mAllocatedTrafficChannelMap = new HashMap<>();
    private final Map<MotorolaTypeIIChannel,Call> mCallMap = new HashMap<>();
    private final TrafficChannelTeardownMonitor mTrafficChannelTeardownMonitor = new TrafficChannelTeardownMonitor();
    private final Channel mParentChannel;
    private final String mPreferredTuner;
    private final DecodeConfigMotorolaTypeII mDecodeConfig;
    private List<Channel> mManagedTrafficChannels;
    private Listener<ChannelEvent> mChannelEventListener;
    private Listener<IDecodeEvent> mDecodeEventListener;
    private CallOutcomes mCallOutcomes;

    /**
     * Call on a voice channel
     * @param event for the call
     * @param to talkgroup or radio that is called
     * @param encrypted true if the call is flagged as encrypted
     * @param digital true if the channel was granted for digital voice
     * @param granted true if the call is from a channel grant, or false if it is from a group update for a call
     * whose grant was not received
     */
    private record Call(DecodeEvent event, Identifier to, boolean encrypted, boolean digital, boolean granted)
    {
    }

    /**
     * Constructs an instance
     * @param parentChannel that is the control channel
     * @param decodeConfig for the traffic channels
     */
    public MotorolaTypeIITrafficChannelManager(Channel parentChannel, DecodeConfigMotorolaTypeII decodeConfig)
    {
        mParentChannel = parentChannel;
        mPreferredTuner = getPreferredTuner(parentChannel);
        mDecodeConfig = decodeConfig;
        createTrafficChannels(parentChannel, decodeConfig);
        calls(); //The calls of this control channel are counted (node health reports)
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
    protected synchronized void processControlFrequencyUpdate(long previous, long current, Channel channel)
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
     * Processes a voice channel grant.  Starts a traffic channel for a clear call, analog or digital, and reports an
     * encrypted call without following it.
     * @param message that grants the channel
     * @param identifierCollection for the call
     * @param channel that is granted
     */
    public synchronized void processChannelGrant(ChannelGrant message, IdentifierCollection identifierCollection,
                                                 MotorolaTypeIIChannel channel)
    {
        Call call = getCallRemoveIfStale(channel, message.getTimestamp());
        Identifier to = getToIdentifier(identifierCollection);
        String callOptions = message.getCallOptions();

        if(call != null)
        {
            //A grant is repeated during a call.  The same call can change its call type, for example to an
            //emergency.  A call that changes between clear and encrypted, or between analog and digital, is a
            //different call to this manager: one of the two is followed and the other is not.
            if(call.granted() && Objects.equals(call.to(), to) && call.encrypted() == message.isEncrypted() &&
                call.digital() == message.isDigital())
            {
                call.event().update(message.getTimestamp());
                broadcast(call.event());
                return;
            }

            end(channel, call, message.getTimestamp());
        }

        DecodeEvent grantEvent = DecodeEvent.builder(getEventType(message), message.getTimestamp())
            .channel(channel)
            .details(callOptions.isEmpty() ? TRAFFIC_CHANNEL_GRANT : TRAFFIC_CHANNEL_GRANT + " " + callOptions)
            .identifiers(identifierCollection)
            .protocol(Protocol.MOTOROLA_TYPE_II)
            .build();

        mCallMap.put(channel, new Call(grantEvent, to, message.isEncrypted(), message.isDigital(), true));
        String callKey = CallOutcomes.key(channel.getChannelNumber(), 0);

        //An encrypted call is reported and not followed.
        if(message.isEncrypted())
        {
            grantEvent.setDetails(callOptions);
            calls().tally(callKey, true, CallOutcome.ENCRYPTED);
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
        //Analog voice or digital (P25 Phase 1) voice, as granted.  A traffic channel is reused from call to call.
        trafficChannel.setDecodeConfiguration(getTrafficDecodeConfiguration(message.isDigital()));
        mAllocatedTrafficChannelMap.put(channel, trafficChannel);

        //Counted before the request: one no tuner can take is rejected while it is posted, and the rejection moves
        //the call to noSource.
        calls().tally(callKey, true, CallOutcome.RECORDED);
        //The identifiers of the call go with the request.  The channel state of the traffic channel sends them to its
        //decoder state and audio module when the channel starts.
        getInterModuleEventBus().post(new ChannelStartProcessingRequest(trafficChannel, channel,
            identifierCollection, this));

        broadcast(grantEvent);
    }

    /**
     * Event type for a voice channel grant.  Only a group call has an encryption flag.
     */
    private static DecodeEventType getEventType(ChannelGrant message)
    {
        if(message instanceof GroupGrant)
        {
            return message.isEncrypted() ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP;
        }

        return DecodeEventType.CALL_UNIT_TO_UNIT;
    }

    /**
     * Processes a group call update, which is sent while a group call is in progress.  An update for the call on the
     * channel keeps the event of the call current.  An update for another call means that the grant for that call
     * was not received: the call that was on the channel has ended, and the new call is reported and not followed,
     * because an update does not indicate if the call is analog or digital.
     * @param message for the call
     * @param channel of the call
     */
    public synchronized void processGroupUpdate(GroupUpdate message, MotorolaTypeIIChannel channel)
    {
        Call call = getCallRemoveIfStale(channel, message.getTimestamp());

        if(call != null)
        {
            if(Objects.equals(call.to(), message.getTalkgroup()) && call.encrypted() == message.isEncrypted())
            {
                call.event().update(message.getTimestamp());
                broadcast(call.event());
                return;
            }

            end(channel, call, message.getTimestamp());
        }

        String callOptions = message.getCallOptions();
        DecodeEvent event = DecodeEvent.builder(message.isEncrypted() ? DecodeEventType.CALL_GROUP_ENCRYPTED :
                DecodeEventType.CALL_IN_PROGRESS, message.getTimestamp())
            .channel(channel)
            .details(callOptions.isEmpty() ? GROUP_UPDATE : GROUP_UPDATE + " " + callOptions)
            .identifiers(new IdentifierCollection(message.getIdentifiers()))
            .protocol(Protocol.MOTOROLA_TYPE_II)
            .build();

        mCallMap.put(channel, new Call(event, message.getTalkgroup(), message.isEncrypted(), false, false));
        broadcast(event);
    }

    /**
     * Ends a call that another call has replaced on the channel, and stops its traffic channel.  The traffic channel
     * returns to the pool when it has stopped.
     * @param channel of the call
     * @param call to end
     * @param timestamp of the message for the call that replaces it
     */
    private void end(MotorolaTypeIIChannel channel, Call call, long timestamp)
    {
        mCallMap.remove(channel);
        call.event().end(timestamp);
        broadcast(call.event());
        Channel trafficChannel = mAllocatedTrafficChannelMap.remove(channel);

        if(trafficChannel != null)
        {
            broadcast(new ChannelEvent(trafficChannel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Retrieves the call on the channel, removing it when it is stale relative to the timestamp, the same as
     * P25TrafficChannelManager.getTrackerRemoveIfStale().  Only calls without an allocated traffic channel (e.g. the
     * start was rejected) are checked, since the call of an allocated channel is ended when the channel stops.
     */
    private Call getCallRemoveIfStale(MotorolaTypeIIChannel channel, long timestamp)
    {
        Call call = mCallMap.get(channel);

        if(call != null && !mAllocatedTrafficChannelMap.containsKey(channel))
        {
            DecodeEvent event = call.event();
            long lastUpdate = event.getTimeEnd() > 0 ? event.getTimeEnd() : event.getTimeStart();

            if(timestamp - lastUpdate > STALE_EVENT_THRESHOLD_MS)
            {
                mCallMap.remove(channel);
                call = null;
            }
        }

        return call;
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
     * Creates the decode configuration for the traffic channel of a call.
     * @param digital true for a call that was granted for digital voice
     */
    private DecodeConfigMotorolaTypeII getTrafficDecodeConfiguration(boolean digital)
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        config.setBandplanType(mDecodeConfig.getBandplanType());
        config.setObtBaseFrequency(mDecodeConfig.getObtBaseFrequency());
        config.setObtSpacing(mDecodeConfig.getObtSpacing());
        config.setObtOffset(mDecodeConfig.getObtOffset());
        config.setTrafficChannelPoolSize(mDecodeConfig.getTrafficChannelPoolSize());
        config.setAnalogDeemphasis(mDecodeConfig.getAnalogDeemphasis());
        config.setSite(mDecodeConfig.getSite());
        config.setNoiseReduction(mDecodeConfig.getNoiseReduction());
        config.setDigitalVoice(digital);
        return config;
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
    public synchronized void stop()
    {
        mAvailableTrafficChannelQueue.clear();

        for(Channel channel : new ArrayList<>(mAllocatedTrafficChannelMap.values()))
        {
            broadcast(new ChannelEvent(channel, ChannelEvent.Event.REQUEST_DISABLE));
        }
    }

    /**
     * Talkgroup or radio that is called, or null.
     */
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
        public void receive(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            //Channel events for every channel arrive here, on the thread of whichever channel is starting or
            //stopping.  Only take the lock of the manager for one of its own traffic channels: a thread that is
            //starting an unrelated channel must not wait for a lock that is held while this manager starts a call.
            if(channel.isTrafficChannel() && mManagedTrafficChannels.contains(channel) &&
                (channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP ||
                 channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED))
            {
                synchronized(MotorolaTypeIITrafficChannelManager.this)
                {
                    process(channelEvent);
                }
            }
        }

        private void process(ChannelEvent channelEvent)
        {
            Channel channel = channelEvent.getChannel();

            //Null when another call replaced the call of this traffic channel, which ended the call then
            MotorolaTypeIIChannel allocated = getChannel(channel);

            if(allocated != null)
            {
                mAllocatedTrafficChannelMap.remove(allocated);

                if(channelEvent.getEvent() == ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP)
                {
                    Call call = mCallMap.remove(allocated);

                    if(call != null)
                    {
                        call.event().end(System.currentTimeMillis());
                        broadcast(call.event());
                    }
                }
                else
                {
                    calls().rejected(CallOutcomes.key(allocated.getChannelNumber(), 0));

                    //Leave the call in place (as P25TrafficChannelManager does) so repeated grants for this call
                    //update the event instead of recreating it and requesting another channel.
                    Call call = mCallMap.get(allocated);

                    if(call != null)
                    {
                        call.event().setDetails((channelEvent.getDescription() != null ?
                            channelEvent.getDescription() : CHANNEL_START_REJECTED) + " - " + call.event().getDetails());
                        broadcast(call.event());
                    }
                }
            }

            if(!mAvailableTrafficChannelQueue.contains(channel))
            {
                mAvailableTrafficChannelQueue.add(channel);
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
