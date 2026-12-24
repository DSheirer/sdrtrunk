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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.health.CallOutcome;
import io.github.dsheirer.health.CallTally;
import io.github.dsheirer.health.HealthRegistry;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.channel.EDACSChannel;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.ea.DataGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Checks that one EDACS call produces one call event, whether or not its traffic channel can be started.
 */
class EDACSTrafficChannelManagerTest
{
    private static final long FREQUENCY = 851175000L;

    /**
     * Stands in for ChannelProcessingManager.  Rejects starts synchronously with TUNER UNAVAILABLE, like
     * ChannelProcessingManager does when no tuner can reach the frequency.
     */
    private static class FakeChannelProcessingManager
    {
        private final EDACSTrafficChannelManager mManager;
        private final boolean mReject;
        private int mStartRequests;
        private Channel mLastChannel;

        FakeChannelProcessingManager(EDACSTrafficChannelManager manager, boolean reject)
        {
            mManager = manager;
            mReject = reject;
        }

        @Subscribe
        public void start(ChannelStartProcessingRequest request)
        {
            mStartRequests++;
            mLastChannel = request.getChannel();

            if(mReject)
            {
                mManager.getChannelEventListener().receive(new ChannelEvent(request.getChannel(),
                    ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED, "TUNER UNAVAILABLE"));
            }
        }
    }

    private static EDACSTrafficChannelManager manager(Set<IDecodeEvent> events)
    {
        EDACSTrafficChannelManager manager = new EDACSTrafficChannelManager(4);
        manager.createTrafficChannels(new Channel("EDACS", Channel.ChannelType.STANDARD), new DecodeConfigEDACS());
        manager.addDecodeEventListener(events::add);
        return manager;
    }

    private static EDACSChannel lcn1()
    {
        return new EDACSChannel(1, FREQUENCY);
    }

    /**
     * Creates a digital group call assignment or update on LCN 1.
     */
    private static DigitalGroupCall message(int talkgroup, int source, long timestamp, boolean update)
    {
        int word1 = (0x03 << 23) | (1 << 17) | (update ? 1 << 16 : 0) | talkgroup;
        return new DigitalGroupCall(EDACSTestFrames.control(word1, source), false, timestamp);
    }

    private static void grant(EDACSTrafficChannelManager manager, EDACSChannel channel, int talkgroup, long timestamp)
    {
        grant(manager, channel, talkgroup, timestamp, false);
    }

    private static void grant(EDACSTrafficChannelManager manager, EDACSChannel channel, int talkgroup, long timestamp,
                              boolean update)
    {
        IdentifierCollection ic = new IdentifierCollection(List.of(new EDACSTalkgroup(talkgroup)));
        manager.processChannelGrant(message(talkgroup, 0, timestamp, update), ic, channel);
    }

    private static void data(EDACSTrafficChannelManager manager, int talkgroup, long timestamp)
    {
        DataGroupCall message = new DataGroupCall(EDACSTestFrames.control((0x02 << 23) | (1 << 17) | talkgroup, 0),
            false, timestamp);
        manager.processDataCall(message, new IdentifierCollection(message.getIdentifiers()), lcn1());
    }

    @Test
    void repeatedDataAssignmentsAreOneEvent()
    {
        List<IDecodeEvent> broadcasts = new ArrayList<>();
        EDACSTrafficChannelManager manager = manager(Collections.newSetFromMap(new IdentityHashMap<>()));
        manager.addDecodeEventListener(broadcasts::add);
        long start = System.currentTimeMillis();

        for(int x = 0; x < 10; x++)
        {
            data(manager, 530, start + (x * 200));
        }

        assertEquals(2, broadcasts.size(), "the event is broadcast at the start and then once a second");
        assertSame(broadcasts.getFirst(), broadcasts.getLast());
        assertEquals(1800, broadcasts.getFirst().getDuration());

        //The call goes stale: one last broadcast, with the time of the last assignment as the end
        manager.checkStaleCalls(start + 4000);
        assertEquals(2, broadcasts.size());
        manager.checkStaleCalls(start + 5000);
        manager.checkStaleCalls(start + 6000);
        assertEquals(3, broadcasts.size());
        assertEquals(1800, broadcasts.getLast().getDuration());

        //The same talkgroup again is another call, and so is another talkgroup
        data(manager, 530, start + 6500);
        data(manager, 531, start + 6600);
        assertEquals(3, broadcasts.stream().distinct().count());
    }

    @Test
    void voiceCallEndsTheDataCallOnItsWorkingChannel()
    {
        List<IDecodeEvent> broadcasts = new ArrayList<>();
        EDACSTrafficChannelManager manager = manager(Collections.newSetFromMap(new IdentityHashMap<>()));
        manager.addDecodeEventListener(broadcasts::add);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        long start = System.currentTimeMillis();
        data(manager, 530, start);
        assertEquals(0, cpm.mStartRequests);
        grant(manager, lcn1(), 530, start + 500);
        assertEquals(1, cpm.mStartRequests);
        assertEquals(List.of(DecodeEventType.DATA_CALL, DecodeEventType.DATA_CALL, DecodeEventType.CALL_GROUP),
            broadcasts.stream().map(IDecodeEvent::getEventType).toList());

        //The data call has ended, so the stale check does not broadcast it again
        manager.checkStaleCalls(start + 3400);
        assertEquals(3, broadcasts.size());
    }

    @Test
    void repeatedGrantsAfterRejectedStartUpdateOneEventAndTryAgain()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, true);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();

        //EDACS repeats the grant several times a second for the whole call
        for(int x = 0; x < 10; x++)
        {
            grant(manager, channel, 530, start + (x * 200));
        }

        assertEquals(1, events.size(), "one call should produce one event");
        assertEquals(2, cpm.mStartRequests, "the start is tried again once a second, not on each update");
        assertEquals("TUNER UNAVAILABLE - Traffic Channel Grant - LCN 1", events.iterator().next().getDetails());
    }

    @Test
    void trafficVoiceUpdatesTheGrantEvent()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, start);
        IDecodeEvent grantEvent = events.iterator().next();

        manager.processTrafficVoice(cpm.mLastChannel, start + 1500);

        assertEquals(1, events.size(), "traffic voice should update the grant event, not add one");
        assertSame(grantEvent, events.iterator().next());
        assertEquals(1500, grantEvent.getDuration());
    }

    @Test
    void sameTalkgroupAfterStaleGapIsANewCall()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        EventBus bus = new EventBus();
        bus.register(new FakeChannelProcessingManager(manager, true));
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, start);
        grant(manager, channel, 530, start + 10000);

        assertEquals(2, events.size(), "a grant after the stale threshold should start a new event");
    }

    @Test
    void updatesTrailingAChannelDropDoNotRestartTheChannel()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, start);
        manager.processTrafficVoice(cpm.mLastChannel, start + 1000);

        //The site drops the channel and the traffic channel is torn down
        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 2000);
        manager.getChannelEventListener().receive(new ChannelEvent(cpm.mLastChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));

        //Updates for the call that just ended are still arriving from the control channel
        grant(manager, channel, 530, start + 2300, true);
        grant(manager, channel, 530, start + 2900, true);
        assertEquals(1, cpm.mStartRequests, "trailing updates should not start the traffic channel again");
        assertEquals(1, events.size(), "trailing updates should not create another call event");

        //An update for another talkgroup, or a new assignment, on that LCN is a call to follow
        grant(manager, channel, 531, start + 3000, true);
        assertEquals(2, cpm.mStartRequests, "an update for another talkgroup is a call in progress to join");

        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 4000);
        manager.getChannelEventListener().receive(new ChannelEvent(cpm.mLastChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        grant(manager, channel, 531, start + 4500, false);
        assertEquals(3, cpm.mStartRequests, "a new assignment straight after a drop is a new call");

        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 6000);
        manager.getChannelEventListener().receive(new ChannelEvent(cpm.mLastChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        grant(manager, channel, 531, start + 9000, true);
        assertEquals(4, cpm.mStartRequests, "an update long after the drop is a call in progress to join");
    }

    private static void grant(EDACSTrafficChannelManager manager, EDACSChannel channel, int talkgroup, int source,
                              long timestamp, boolean update)
    {
        IdentifierCollection ic = new IdentifierCollection(List.of(new EDACSTalkgroup(talkgroup),
            new EDACSRadio(source, Role.FROM)));
        manager.processChannelGrant(message(talkgroup, source, timestamp, update), ic, channel);
    }

    @Test
    void assignmentBeforeTheDroppedChannelStopsStartsWhenItHasStopped()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, 102, start, false);
        manager.processTrafficVoice(cpm.mLastChannel, start + 1000);
        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 2000);
        Channel dropped = cpm.mLastChannel;

        //The next over on the same LCN and talkgroup is assigned before the dropped channel has finished stopping
        grant(manager, channel, 530, 3599, start + 2100, false);
        assertEquals(1, cpm.mStartRequests, "the new call waits for the dropped channel to stop");

        manager.getChannelEventListener().receive(new ChannelEvent(dropped,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        assertEquals(2, cpm.mStartRequests, "the new call starts once the dropped channel has stopped");
        assertEquals(2, events.size(), "the new call has its own event");
    }

    @Test
    void trafficCallEndEndsTheGrantEvent()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, start);
        manager.processTrafficVoice(cpm.mLastChannel, start + 1000);
        manager.processTrafficCallEnd(cpm.mLastChannel, start + 1400);

        IDecodeEvent event = events.iterator().next();
        assertEquals(1, events.size());
        assertEquals(1400, event.getDuration(), "the call should end when the voice stops");
    }

    /**
     * Creates a manager for a control channel that has a preferred tuner.
     */
    private static EDACSTrafficChannelManager manager(Channel parent, FakeChannelProcessingManager[] cpm, boolean reject)
    {
        EDACSTrafficChannelManager manager = new EDACSTrafficChannelManager(1);
        manager.createTrafficChannels(parent, new DecodeConfigEDACS());
        cpm[0] = new FakeChannelProcessingManager(manager, reject);
        EventBus bus = new EventBus();
        bus.register(cpm[0]);
        manager.setInterModuleEventBus(bus);
        return manager;
    }

    @Test
    void trafficChannelUsesTheControlChannelPreferredTuner()
    {
        Channel parent = new Channel("EDACS", Channel.ChannelType.STANDARD);
        SourceConfigTuner source = new SourceConfigTuner();
        source.setPreferredTuner("Tuner A");
        parent.setSourceConfiguration(source);
        FakeChannelProcessingManager[] cpm = new FakeChannelProcessingManager[1];
        EDACSTrafficChannelManager manager = manager(parent, cpm, false);

        grant(manager, lcn1(), 531, System.currentTimeMillis());
        assertEquals(1, cpm[0].mStartRequests);
        SourceConfigTuner traffic = assertInstanceOf(SourceConfigTuner.class,
            cpm[0].mLastChannel.getSourceConfiguration());
        assertEquals("Tuner A", traffic.getPreferredTuner());
        assertEquals(FREQUENCY, traffic.getFrequency());
    }

    @Test
    void callsAreCountedForNodeHealthReports()
    {
        Channel parent = new Channel("EDACS", Channel.ChannelType.STANDARD);
        FakeChannelProcessingManager[] cpm = new FakeChannelProcessingManager[1];
        EDACSTrafficChannelManager manager = manager(parent, cpm, false);
        CallTally tally = HealthRegistry.getInstance().calls(parent);
        List<IDecodeEvent> events = new ArrayList<>();
        manager.addDecodeEventListener(events::add);
        long start = System.currentTimeMillis();

        //A call that gets the only traffic channel is recorded, and its updates are not counted again
        grant(manager, lcn1(), 531, start);
        grant(manager, lcn1(), 531, start + 500, true);
        assertEquals(1, tally.getStarted());
        assertEquals(1, tally.get(CallOutcome.RECORDED));

        //A call on another LCN while the traffic channel is busy has no recorder
        grant(manager, new EDACSChannel(2, FREQUENCY + 25000), 532, start + 600);
        assertEquals(2, tally.getStarted());
        assertEquals(1, tally.get(CallOutcome.NO_RECORDER));

        //A call on an LCN with no frequency
        grant(manager, new EDACSChannel(3, 0), 533, start + 700);
        assertEquals(3, tally.getStarted());
        assertEquals(1, tally.get(CallOutcome.NO_FREQUENCY));

        //The traffic channel finds the first call encrypted
        manager.processTrafficEncrypted(cpm[0].mLastChannel);
        assertEquals(3, tally.getStarted());
        assertEquals(0, tally.get(CallOutcome.RECORDED));
        assertEquals(1, tally.get(CallOutcome.ENCRYPTED));
        assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, events.getFirst().getEventType());
    }

    @Test
    void rejectedStartIsCountedAsNoSource()
    {
        Channel parent = new Channel("EDACS", Channel.ChannelType.STANDARD);
        FakeChannelProcessingManager[] cpm = new FakeChannelProcessingManager[1];
        EDACSTrafficChannelManager manager = manager(parent, cpm, true);
        CallTally tally = HealthRegistry.getInstance().calls(parent);

        grant(manager, lcn1(), 531, System.currentTimeMillis());
        assertEquals(1, tally.getStarted());
        assertEquals(0, tally.get(CallOutcome.RECORDED));
        assertEquals(1, tally.get(CallOutcome.NO_SOURCE));
    }

    /**
     * Collects the requests that the manager makes to stop a traffic channel.
     */
    private static List<ChannelEvent> stopRequests(EDACSTrafficChannelManager manager)
    {
        List<ChannelEvent> requests = new ArrayList<>();
        manager.setChannelEventListener(event ->
        {
            if(event.getEvent() == ChannelEvent.Event.REQUEST_DISABLE)
            {
                requests.add(event);
            }
        });
        return requests;
    }

    private static void stopped(EDACSTrafficChannelManager manager, Channel trafficChannel)
    {
        manager.getChannelEventListener().receive(new ChannelEvent(trafficChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
    }

    /**
     * The call event whose calling radio has the value.
     */
    private static IDecodeEvent eventFrom(Set<IDecodeEvent> events, int source)
    {
        for(IDecodeEvent event : events)
        {
            if(event.getIdentifierCollection().getIdentifiers(Role.FROM).contains(new EDACSRadio(source, Role.FROM)))
            {
                return event;
            }
        }

        throw new AssertionError("no call event from radio " + source);
    }

    @Test
    void callEndsAtItsLastActivityNotWhenTheTrafficChannelStops()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);
        List<ChannelEvent> stopRequests = stopRequests(manager);

        //A call a minute ago, so that an end time taken from the clock would show
        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis() - 60000;
        grant(manager, channel, 530, 102, start, false);
        grant(manager, channel, 530, 102, start + 500, true);
        manager.processTrafficVoice(cpm.mLastChannel, start + 1200);
        IDecodeEvent event = events.iterator().next();

        //Nothing more is heard.  The call goes stale, and its traffic channel is told to stop 5 seconds after the
        //last activity.
        manager.checkStaleCalls(start + 1200 + 3000);
        assertTrue(stopRequests.isEmpty(), "a stale call keeps its traffic channel until the teardown time");
        manager.checkStaleCalls(start + 1200 + 5000);
        assertEquals(1, stopRequests.size());
        assertSame(cpm.mLastChannel, stopRequests.getFirst().getChannel());
        assertEquals(1200, event.getDuration());

        stopped(manager, cpm.mLastChannel);
        assertEquals(1200, event.getDuration(), "the time the traffic channel took to stop is not part of the call");
        assertEquals(1, events.size());
    }

    @Test
    void voiceKeepsACallAliveWhenTheControlChannelFades()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);
        List<ChannelEvent> stopRequests = stopRequests(manager);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis() - 60000;
        grant(manager, channel, 530, 102, start, false);

        //The control channel is lost after the assignment, and the traffic channel decodes voice for 8 seconds
        for(int elapsed = 500; elapsed <= 8000; elapsed += 500)
        {
            manager.processTrafficVoice(cpm.mLastChannel, start + elapsed);
            manager.checkStaleCalls(start + elapsed + 100);
        }

        assertTrue(stopRequests.isEmpty(), "a traffic channel that still decodes voice is not stopped");
        assertEquals(1, events.size());
        assertEquals(8000, events.iterator().next().getDuration());

        //The voice stops
        manager.checkStaleCalls(start + 8000 + 4900);
        assertTrue(stopRequests.isEmpty());
        manager.checkStaleCalls(start + 8000 + 5000);
        assertEquals(1, stopRequests.size(), "the traffic channel is stopped 5 seconds after the last voice");
        assertEquals(8000, events.iterator().next().getDuration());
    }

    @Test
    void stopLeavesNoCallWaitingToStartATrafficChannel()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        //Once the control channel stops, a traffic channel reports that it has stopped while it is being told to
        boolean[] stopping = {false};
        manager.setChannelEventListener(event ->
        {
            if(stopping[0] && event.getEvent() == ChannelEvent.Event.REQUEST_DISABLE)
            {
                stopped(manager, event.getChannel());
            }
        });

        //A second call on the LCN is waiting for the traffic channel of the first to stop
        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, 102, start, false);
        grant(manager, channel, 531, 3599, start + 100, false);
        assertEquals(1, cpm.mStartRequests);

        stopping[0] = true;
        manager.stop();
        assertEquals(1, cpm.mStartRequests, "the waiting call must not start a traffic channel after the stop");

        //A message that the control channel had still to process
        int eventCount = events.size();
        grant(manager, channel, 532, 102, start + 300, false);
        grant(manager, new EDACSChannel(2, FREQUENCY + 25000), 533, 102, start + 300, false);
        assertEquals(1, cpm.mStartRequests, "a stopped control channel follows no calls");
        assertEquals(eventCount, events.size());

        //Started again, it follows calls again
        stopping[0] = false;
        manager.start();
        grant(manager, channel, 534, 102, start + 400, false);
        manager.stop();
        assertEquals(2, cpm.mStartRequests);
    }

    @Test
    void anotherRadioOnTheSameTalkgroupIsANewCall()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);
        List<ChannelEvent> stopRequests = stopRequests(manager);

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, 102, start, false);
        Channel first = cpm.mLastChannel;
        grant(manager, channel, 530, 102, start + 500, true);

        //An update that does not name the calling radio is not from another radio
        grant(manager, channel, 530, start + 700, true);
        assertTrue(stopRequests.isEmpty());
        assertEquals(1, events.size());

        //Another radio is assigned the same LCN for the same talkgroup, with no channel drop decoded between them
        grant(manager, channel, 530, 3599, start + 1000, false);
        assertEquals(1, stopRequests.size(), "the traffic channel has the identifiers of the first radio");
        assertSame(first, stopRequests.getFirst().getChannel());
        assertEquals(1, cpm.mStartRequests);

        stopped(manager, first);
        assertEquals(2, cpm.mStartRequests);
        assertEquals(2, events.size(), "each radio has its own call event");
        assertEquals(700, eventFrom(events, 102).getDuration());
        assertEquals(start + 1000, eventFrom(events, 3599).getTimeStart());

        //The updates that follow are for the second radio
        grant(manager, channel, 530, 3599, start + 1500, true);
        assertEquals(1, stopRequests.size());
        assertEquals(2, events.size());
        assertEquals(500, eventFrom(events, 3599).getDuration());
    }

    @Test
    void trailingUpdateDoesNotTakeTheChannelBackFromTheNextCall()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);
        List<ChannelEvent> stopRequests = stopRequests(manager);

        //The site drops the channel at the end of the first radio's call, and the next radio is assigned the LCN
        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis();
        grant(manager, channel, 530, 102, start, false);
        manager.processTrafficVoice(cpm.mLastChannel, start + 1000);
        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 2000);
        stopped(manager, cpm.mLastChannel);
        grant(manager, channel, 530, 3599, start + 2100, false);
        assertEquals(2, cpm.mStartRequests);

        //A late update for the first radio's call
        grant(manager, channel, 530, 102, start + 2300, true);
        assertTrue(stopRequests.isEmpty(), "the second radio keeps the traffic channel");
        assertEquals(2, cpm.mStartRequests);
        assertEquals(2, events.size());

        //The same when the first call is replaced without a channel drop
        grant(manager, channel, 530, 7001, start + 2500, false);
        assertEquals(1, stopRequests.size());
        grant(manager, channel, 530, 3599, start + 2600, true);
        stopped(manager, cpm.mLastChannel);
        assertEquals(3, cpm.mStartRequests);
        grant(manager, channel, 530, 3599, start + 2800, true);
        assertEquals(1, stopRequests.size(), "the third radio keeps the traffic channel");
        assertEquals(3, cpm.mStartRequests);
        assertEquals(3, events.size());
        assertEquals(start + 2500, eventFrom(events, 7001).getTimeStart());
    }

    @Test
    void callStartsAtOnceWhenTheTrafficChannelStopsAsItIsAsked()
    {
        Set<IDecodeEvent> events = Collections.newSetFromMap(new IdentityHashMap<>());
        EDACSTrafficChannelManager manager = manager(events);
        FakeChannelProcessingManager cpm = new FakeChannelProcessingManager(manager, false);
        EventBus bus = new EventBus();
        bus.register(cpm);
        manager.setInterModuleEventBus(bus);

        //The channel processing manager stops the traffic channel, and says so, before the request to stop returns
        manager.setChannelEventListener(event ->
        {
            if(event.getEvent() == ChannelEvent.Event.REQUEST_DISABLE)
            {
                stopped(manager, event.getChannel());
            }
        });

        EDACSChannel channel = lcn1();
        long start = System.currentTimeMillis() - 60000;
        grant(manager, channel, 530, 102, start, false);
        grant(manager, channel, 530, 3599, start + 1000, false);
        assertEquals(2, cpm.mStartRequests);
        assertEquals(2, events.size());

        //A late update for the first radio, and then the updates of the second
        grant(manager, channel, 530, 102, start + 1200, true);
        grant(manager, channel, 530, 3599, start + 1300, true);
        assertEquals(2, cpm.mStartRequests);
        assertEquals(2, events.size());
        assertEquals(300, eventFrom(events, 3599).getDuration());

        //The site drops the channel, and the same radio is assigned it again
        manager.processTrafficChannelDrop(cpm.mLastChannel, start + 2000);
        grant(manager, channel, 530, 3599, start + 2100, false);
        assertEquals(3, cpm.mStartRequests);
        assertEquals(3, events.size());

        //The call goes quiet and is stopped by the stale call check, and the LCN can be used again
        manager.checkStaleCalls(start + 2100 + 5000);
        grant(manager, channel, 531, 102, start + 9000, false);
        assertEquals(4, cpm.mStartRequests);
        assertEquals(4, events.size());
    }

}
