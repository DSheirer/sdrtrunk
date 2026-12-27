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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.protocol.Protocol;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests which control channel messages the decoder state follows to a traffic channel.
 */
class EDACSDecoderStateTest
{
    private static final int TALKGROUP = 1234;
    private static final int SOURCE = 5678;
    private static final long CLEAR_IV = 0x6969696969696969L;
    private static final long[] ENCRYPTED_IV = {0xE76830C9CBE8892CL, 0xAB4EC8EBCB157529L, 0x3C22D9F7ED84F6EDL};
    private final List<ChannelStartProcessingRequest> mStartRequests = new ArrayList<>();
    private final List<DecoderStateEvent> mTrafficStateEvents = new ArrayList<>();
    private EDACSTrafficChannelManager mManager;
    private EDACSDecoderState mDecoderState;

    @BeforeEach
    void setUp()
    {
        setUp(4);
    }

    /**
     * Creates the control channel decoder state and its traffic channel manager.
     * @param trafficChannelPoolSize number of traffic channels
     */
    private void setUp(int trafficChannelPoolSize)
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851175000,851225000,851425000,851475000,851937500");
        Channel channel = new Channel("EDACS", Channel.ChannelType.STANDARD);
        channel.setDecodeConfiguration(config);

        mManager = new EDACSTrafficChannelManager(trafficChannelPoolSize);
        mManager.createTrafficChannels(channel, config);
        EventBus eventBus = new EventBus();
        eventBus.register(this);
        mManager.setInterModuleEventBus(eventBus);
        mStartRequests.clear();
        mTrafficStateEvents.clear();
        mDecoderState = new EDACSDecoderState(channel, mManager);
    }

    /**
     * Follows a digital group call to LCN 1 and creates the decoder state of its traffic channel.
     */
    private EDACSDecoderState trafficDecoderState()
    {
        receive((0x03 << 23) | (1 << 17) | TALKGROUP, SOURCE);
        EDACSDecoderState traffic = new EDACSDecoderState(mStartRequests.getFirst().getChannel(), mManager);
        traffic.setDecoderStateListener(mTrafficStateEvents::add);
        return traffic;
    }

    private static VoiceMessage voice(long initializationVector)
    {
        return new VoiceMessage(EDACSTestFrames.proVoice(0x2175, initializationVector), System.currentTimeMillis());
    }

    private static SyncLossMessage syncLoss()
    {
        return new SyncLossMessage(System.currentTimeMillis(), 96, Protocol.EDACS);
    }

    @Subscribe
    public void start(ChannelStartProcessingRequest request)
    {
        mStartRequests.add(request);
    }

    private void receive(int word1, int word2)
    {
        mDecoderState.receive(EDACSMessageFactory.create(EDACSTestFrames.control(word1, word2), false,
            System.currentTimeMillis()));
    }

    @Test
    void followsADigitalGroupCall()
    {
        receive((0x03 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        assertEquals(1, mStartRequests.size());
        assertEquals(851937500L, mStartRequests.getFirst().getChannelDescriptor().getDownlinkFrequency());
    }

    @Test
    void followsAnAnalogGroupCallAnAllCallAndAnIndividualCall()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mManager.addDecodeEventListener(events::add);
        receive((0x06 << 23) | (1 << 17) | TALKGROUP, SOURCE);
        receive((0x16 << 23) | (2 << 17), SOURCE);
        receive((0x10 << 23) | 4321, (3 << 20) | SOURCE);
        assertEquals(3, mStartRequests.size());

        //The all call is to talkgroup 0
        assertEquals(List.of(new EDACSTalkgroup(EDACSTalkgroup.ALLCALL_TALKGROUP)),
            mStartRequests.get(1).getIdentifierCollection().getIdentifiers(Role.TO));

        assertEquals(List.of(DecodeEventType.CALL_GROUP, DecodeEventType.CALL_GROUP, DecodeEventType.CALL_UNIT_TO_UNIT),
            events.stream().map(IDecodeEvent::getEventType).toList());
    }

    @Test
    void loginIsARegisterEvent()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mDecoderState.addDecodeEventListener(events::add);
        receive((0x19 << 23) | TALKGROUP, SOURCE);

        assertEquals(1, events.size());
        assertEquals(DecodeEventType.REGISTER, events.getFirst().getEventType());
        assertEquals(List.of(new EDACSTalkgroup(TALKGROUP)),
            events.getFirst().getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(new EDACSRadio(SOURCE, Role.FROM)),
            events.getFirst().getIdentifierCollection().getIdentifiers(Role.FROM));
    }

    @Test
    void doesNotFollowATdmaOrDataGroupCall()
    {
        receive((0x01 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        receive((0x02 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void extendedAddressingDataGroupCallIsAnEvent()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mManager.addDecodeEventListener(events::add);
        receive((0x02 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        assertEquals(1, events.size());
        IDecodeEvent event = events.getFirst();
        assertEquals(DecodeEventType.DATA_CALL, event.getEventType());
        assertEquals("Data Channel Grant - LCN 5 - GROUP", event.getDetails());
        assertEquals(851937500L, event.getChannelDescriptor().getDownlinkFrequency());
        assertEquals(List.of(new EDACSTalkgroup(TALKGROUP)), event.getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(new EDACSRadio(SOURCE, Role.FROM)),
            event.getIdentifierCollection().getIdentifiers(Role.FROM));

        //Call queued status, no channel, and no talkgroup
        receive((0x02 << 23) | (29 << 17) | TALKGROUP, SOURCE);
        receive((0x02 << 23) | TALKGROUP, SOURCE);
        receive((0x02 << 23) | (4 << 17), SOURCE);
        assertEquals(1, events.size());
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void standardDataCallIsAnEvent()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mManager.addDecodeEventListener(events::add);

        //From radio 5678 on port 43, then the reply to it on the same LCN
        receiveStandard((5 << 25) | (1 << 24) | (1 << 23) | (5 << 20) | (4 << 15) | (1 << 14) | SOURCE, 3 << 20);
        receiveStandard((5 << 25) | (1 << 24) | (5 << 20) | (4 << 15) | (1 << 14) | SOURCE, 3 << 20);

        //A data call to a group, and one that is denied
        receiveStandard((5 << 25) | (2 << 15) | 457, 0);
        receiveStandard((5 << 25) | (31 << 15) | 457, 0);

        List<IDecodeEvent> calls = events.stream().distinct().toList();
        assertEquals(List.of("Data Channel Grant - LCN 4 - INDIVIDUAL FROM RADIO PORT 43",
            "Data Channel Grant - LCN 4 - INDIVIDUAL TO RADIO PORT 43",
            "Data Channel Grant - LCN 2 - GROUP TO RADIO PORT 0"),
            calls.stream().map(IDecodeEvent::getDetails).toList());
        assertTrue(calls.stream().allMatch(event -> event.getEventType() == DecodeEventType.DATA_CALL));
        assertEquals(List.of(new EDACSRadio(SOURCE, Role.FROM)),
            calls.getFirst().getIdentifierCollection().getIdentifiers(Role.FROM));
        assertEquals(List.of(new EDACSRadio(SOURCE, Role.TO)),
            calls.get(1).getIdentifierCollection().getIdentifiers(Role.TO));
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void doesNotFollowACallWithoutAChannel()
    {
        //LCN 29 is the call queued status and LCN 0 is not a channel
        receive((0x03 << 23) | (29 << 17) | TALKGROUP, SOURCE);
        receive((0x03 << 23) | TALKGROUP, SOURCE);

        //A system test call is an individual call with no target and no source
        receive(0x10 << 23, 3 << 20);
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void clearTransmissionEndLeavesTheTrafficChannelUp()
    {
        EDACSDecoderState traffic = trafficDecoderState();
        traffic.receive(voice(CLEAR_IV));
        assertEquals(State.CALL, mTrafficStateEvents.getLast().getState());

        traffic.receive(syncLoss());
        assertEquals(Event.DECODE, mTrafficStateEvents.getLast().getEvent());
        assertEquals(State.ACTIVE, mTrafficStateEvents.getLast().getState());

        //The next transmission of the call
        traffic.receive(voice(CLEAR_IV));
        assertEquals(State.CALL, mTrafficStateEvents.getLast().getState());
    }

    @Test
    void clearVoiceAfterAnEncryptedTransmissionKeepsTheTrafficChannelUp()
    {
        //The channel state as SingleChannelState keeps it: only an active state is taken from a decoder state, and
        //a state that the current one can't change to is refused
        StateMachine channelState = new StateMachine(0, State.SINGLE_CHANNEL_ACTIVE_STATES);
        channelState.setChannelType(Channel.ChannelType.TRAFFIC);
        channelState.setFadeTimeoutBufferMilliseconds(45000);
        channelState.setState(State.ACTIVE);

        EDACSDecoderState traffic = trafficDecoderState();
        traffic.setDecoderStateListener(event ->
        {
            mTrafficStateEvents.add(event);

            if(State.SINGLE_CHANNEL_ACTIVE_STATES.contains(event.getState()))
            {
                channelState.setState(event.getState());
            }
        });

        for(long iv : ENCRYPTED_IV)
        {
            traffic.receive(voice(iv));
        }

        assertEquals(State.ENCRYPTED, channelState.getState());

        //A loss of sync is not the site dropping the channel, so the traffic channel is left up
        traffic.receive(syncLoss());
        assertEquals(Event.DECODE, mTrafficStateEvents.getLast().getEvent());
        assertEquals(State.ENCRYPTED, channelState.getState());

        //The channel state stays ENCRYPTED.  Clear voice has to count as activity all the same, or the traffic
        //channel is stopped for inactivity while the clear transmission is running.
        channelState.setFadeTimeout(0);
        traffic.receive(voice(CLEAR_IV));
        assertEquals(State.ENCRYPTED, channelState.getState());
        assertTrue(channelState.getFadeTimeout() > System.currentTimeMillis(), "clear voice is activity");
        channelState.checkState();
        assertEquals(State.ENCRYPTED, channelState.getState());
    }

    @Test
    void channelDropStopsTheTrafficChannelAndHoldsOffItsTrailingUpdates()
    {
        EDACSDecoderState traffic = trafficDecoderState();
        traffic.receive(voice(CLEAR_IV));
        traffic.receive(new EndOfTransmission(new CorrectedBinaryMessage(EndOfTransmission.DOTTING_LENGTH),
            System.currentTimeMillis()));
        assertEquals(Event.END, mTrafficStateEvents.getLast().getEvent());
        mManager.getChannelEventListener().receive(new ChannelEvent(mStartRequests.getFirst().getChannel(),
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));

        //A late update for the call that ended does not start a traffic channel, and the next assignment does
        receive((0x03 << 23) | (1 << 17) | (1 << 16) | TALKGROUP, SOURCE);
        assertEquals(1, mStartRequests.size());
        receive((0x03 << 23) | (1 << 17) | TALKGROUP, SOURCE);
        assertEquals(2, mStartRequests.size());
    }

    @Test
    void trafficChannelThatHasStoppedDoesNotReportForTheCallThatFollowsOnIt()
    {
        //One traffic channel, so that the next call gets the one that the first call had
        setUp(1);
        List<IDecodeEvent> events = new ArrayList<>();
        mManager.addDecodeEventListener(events::add);
        EDACSDecoderState first = trafficDecoderState();
        Channel trafficChannel = mStartRequests.getFirst().getChannel();
        first.receive(voice(CLEAR_IV));

        //Another radio is assigned the LCN.  The traffic channel stops, and is started again for that radio's call.
        receive((0x03 << 23) | (1 << 17) | TALKGROUP, SOURCE + 1);
        first.stop();
        mManager.getChannelEventListener().receive(new ChannelEvent(trafficChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        assertEquals(2, mStartRequests.size());
        assertSame(trafficChannel, mStartRequests.get(1).getChannel());
        IDecodeEvent second = events.getLast();
        assertEquals(0, second.getDuration());

        //The decoder of the first call still delivers what it had decoded: encrypted voice and the channel drop
        for(long initializationVector : ENCRYPTED_IV)
        {
            first.receive(voice(initializationVector));
        }

        first.receive(new EndOfTransmission(new CorrectedBinaryMessage(EndOfTransmission.DOTTING_LENGTH),
            System.currentTimeMillis() + 1000));
        assertEquals(0, second.getDuration(), "the second call has not ended");
        assertFalse(second.getDetails().startsWith(EDACSTrafficChannelManager.ENCRYPTED));

        //The decoder state that was started for the second call does report for it
        EDACSDecoderState secondState = new EDACSDecoderState(trafficChannel, mManager);
        secondState.receive(new EndOfTransmission(new CorrectedBinaryMessage(EndOfTransmission.DOTTING_LENGTH),
            System.currentTimeMillis() + 2000));
        assertTrue(second.getDuration() > 0);
    }

    @Test
    void transmissionEndClearsTheEncryptedFrameCount()
    {
        EDACSDecoderState traffic = trafficDecoderState();
        traffic.receive(voice(ENCRYPTED_IV[0]));
        traffic.receive(voice(ENCRYPTED_IV[1]));
        traffic.receive(syncLoss());
        traffic.receive(voice(ENCRYPTED_IV[2]));
        assertEquals(State.CALL, mTrafficStateEvents.getLast().getState(),
            "two encrypted frames of one transmission and one of the next are not three in a row");
    }

    @Test
    void summaryReportsTheSiteFromSystemInformationAndSiteId()
    {
        //System ID 0x1A2B with control channel LCN 11, then site 1 in area 9
        receive(0xFC00000 | 0x1A2B, 11);
        receive(0xFD60121, 0);
        String summary = mDecoderState.getActivitySummary();
        assertTrue(summary.contains("0x1A2B"), summary);
        assertTrue(summary.matches("(?s).*Control Channel LCN\\W+11\\b.*"), summary);
        assertTrue(summary.matches("(?s).*Site ID\\W+1\\b.*"), summary);
        assertTrue(summary.matches("(?s).*Area\\W+9\\b.*"), summary);
    }

    private void receiveStandard(int word1, int word2)
    {
        mDecoderState.receive(EDACSMessageFactory.createStandard(EDACSTestFrames.control(word1, word2), false,
            System.currentTimeMillis()));
    }

    /**
     * Standard digital group call assignment.
     */
    private void receiveStandardCall(int lcn, int talkgroup, int source)
    {
        receiveStandard((2 << 25) | ((source >> 7) << 18) | (lcn << 12) | talkgroup, (source & 0x7F) << 17);
    }

    @Test
    void followsStandardCalls()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mManager.addDecodeEventListener(events::add);
        receiveStandardCall(1, 457, SOURCE);
        receiveStandard((7 << 25) | (5 << 22) | (2 << 15) | 4321, SOURCE);
        receiveStandard((7 << 25) | (1 << 22) | (4 << 15) | 458, 0);
        assertEquals(3, mStartRequests.size());
        assertEquals(List.of(DecodeEventType.CALL_GROUP, DecodeEventType.CALL_UNIT_TO_UNIT,
            DecodeEventType.CALL_INTERCONNECT), events.stream().map(IDecodeEvent::getEventType).toList());

        //The update for the group call does not name the radio, and is not another call
        receiveStandard((7 << 25) | (3 << 22) | (3 << 20) | (1 << 15) | 457, 0);
        assertEquals(3, mStartRequests.size());
        assertEquals(List.of(new EDACSRadio(SOURCE, Role.FROM)),
            events.getFirst().getIdentifierCollection().getIdentifiers(Role.FROM));
    }

    @Test
    void joinsAStandardCallFromItsUpdate()
    {
        receiveStandard((7 << 25) | (3 << 22) | (3 << 20) | (1 << 15) | 457, 0);
        assertEquals(1, mStartRequests.size());
    }

    @Test
    void standardLoginIsARegisterEvent()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        mDecoderState.addDecodeEventListener(events::add);
        receiveStandard((6 << 25) | (457 << 14) | SOURCE, 0);
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.REGISTER, events.getFirst().getEventType());
    }

    @Test
    void networkedSiteInformation()
    {
        int typeD = (7 << 25) | (7 << 22);
        receiveStandard(typeD | (0x08 << 17) | (3 << 12) | 19, 0);
        receiveStandard(typeD | (1 << 17) | (7 << 12) | (2 << 9) | (21 << 4), 0);
        receiveStandard(typeD | (1 << 17) | (4 << 12) | (1 << 9) | (20 << 4), 0);
        String summary = mDecoderState.getActivitySummary();
        assertTrue(summary.contains("19"), summary);
        assertTrue(summary.contains("20 (LCN 4), 21 (LCN 7)"), summary);
        assertFalse(summary.contains("Area"), summary);

        //The control channel is not a voice channel
        receiveStandardCall(3, 457, SOURCE);
        assertTrue(mStartRequests.isEmpty());

        receiveStandard(typeD | (1 << 17), 0);
        assertFalse(mDecoderState.getActivitySummary().contains("21 (LCN 7)"), "the site list was reset");
    }
}
