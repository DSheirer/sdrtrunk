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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.protocol.Protocol;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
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
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851175000,851225000,851425000,851475000,851937500");
        Channel channel = new Channel("EDACS", Channel.ChannelType.STANDARD);
        channel.setDecodeConfiguration(config);

        mManager = new EDACSTrafficChannelManager(4);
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
        traffic.setCurrentFrequency(851175000L);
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
        receive((0x06 << 23) | (1 << 17) | TALKGROUP, SOURCE);
        receive((0x16 << 23) | (2 << 17), SOURCE);
        receive((0x10 << 23) | 4321, (3 << 20) | SOURCE);
        assertEquals(3, mStartRequests.size());
    }

    @Test
    void doesNotFollowATdmaOrDataGroupCall()
    {
        receive((0x01 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        receive((0x02 << 23) | (5 << 17) | TALKGROUP, SOURCE);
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
    void clearCallIsInTheCallState()
    {
        EDACSDecoderState traffic = trafficDecoderState();

        //Two frames that look encrypted do not make the call encrypted, or hold the channel state
        traffic.receive(voice(ENCRYPTED_IV[0]));
        traffic.receive(voice(ENCRYPTED_IV[1]));
        traffic.receive(voice(CLEAR_IV));
        traffic.receive(syncLoss());
        traffic.receive(voice(CLEAR_IV));
        assertEquals(State.CALL, mTrafficStateEvents.getLast().getState());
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
}
