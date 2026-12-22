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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.tetrapol.channel.TetrapolChannel;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.StuffingFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.TransportFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the channel states broadcast by the TETRAPOL decoder state for traffic channel messaging.
 */
public class TetrapolDecoderStateTest
{
    private static final int CODOP_OFFSET = 24;
    private static final int CODOP_CHANNEL_FREE = 0x00;
    private static final int CODOP_START_SPEECH = 0x03;
    private TetrapolDecoderState mDecoderState;
    private final List<DecoderStateEvent> mEvents = new ArrayList<>();

    @BeforeEach
    public void setup()
    {
        mEvents.clear();
        mDecoderState = new TetrapolDecoderState();
        mDecoderState.setDecoderStateListener(mEvents::add);
        mDecoderState.addDecodeEventListener(event -> {});
        mDecoderState.start();
    }

    private static CorrectedBinaryMessage message(int codop)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(64);

        for(int bit = 0; bit < 8; bit++)
        {
            if(((codop >> (7 - bit)) & 1) == 1)
            {
                message.set(CODOP_OFFSET + bit);
            }
        }

        return message;
    }

    private static IMessage vch(int codop, long timestamp)
    {
        return new VoiceChannelSignalling(message(codop), timestamp, true);
    }

    private static IMessage voice(long timestamp, boolean valid)
    {
        return new VoiceFrame(new CorrectedBinaryMessage(128), timestamp, valid, -1, 0);
    }

    /**
     * Receives the message and returns the single state event that it produced, or null when it produced none.
     */
    private DecoderStateEvent receive(IMessage message)
    {
        mEvents.clear();
        mDecoderState.receive(message);
        assertTrue(mEvents.size() <= 1, "Events: " + mEvents);
        return mEvents.isEmpty() ? null : mEvents.getFirst();
    }

    private void assertState(IMessage message, Event event, State state)
    {
        DecoderStateEvent stateEvent = receive(message);
        assertTrue(stateEvent != null, "No state event for " + message);
        assertEquals(event, stateEvent.getEvent());
        assertEquals(state, stateEvent.getState());
    }

    @Test
    public void callLifecycle()
    {
        assertState(new StuffingFrame(new CorrectedBinaryMessage(64), 0, 0), Event.CONTINUATION, State.ACTIVE);
        assertState(vch(CODOP_START_SPEECH, 1000), Event.START, State.CALL);
        assertState(voice(1020, true), Event.CONTINUATION, State.CALL);
        assertState(new StuffingFrame(new CorrectedBinaryMessage(64), 1040, 0), Event.CONTINUATION, State.CALL);
        assertState(vch(CODOP_CHANNEL_FREE, 2000), Event.CONTINUATION, State.ACTIVE);
        assertState(new StuffingFrame(new CorrectedBinaryMessage(64), 2020, 0), Event.CONTINUATION, State.ACTIVE);
    }

    @Test
    public void voiceFramesStartCall()
    {
        assertState(voice(1000, true), Event.CONTINUATION, State.CALL);
    }

    @Test
    public void invalidMessagesDontSustainTheChannel()
    {
        assertEquals(null, receive(voice(1000, false)));
        assertEquals(null, receive(new TransportFrame(new CorrectedBinaryMessage(64), 1000, false, null)));
    }

    @Test
    public void dataMessaging()
    {
        assertState(new TransportFrame(new CorrectedBinaryMessage(64), 1000, true, null), Event.CONTINUATION,
            State.DATA);
    }

    @Test
    public void syncLossEndsCall()
    {
        assertState(voice(1000, true), Event.CONTINUATION, State.CALL);
        assertEquals(null, receive(new SyncLossMessage(1100, 0, Protocol.TETRAPOL)));
        assertState(new StuffingFrame(new CorrectedBinaryMessage(64), 1200, 0), Event.CONTINUATION, State.ACTIVE);
    }

    @Test
    public void voiceFramesIdentifyTrafficChannel()
    {
        assertEquals(ChannelProcessor.ChannelType.UNKNOWN, mDecoderState.getChannelType());
        receive(voice(1000, true));
        assertEquals(ChannelProcessor.ChannelType.TRAFFIC, mDecoderState.getChannelType());
        assertTrue(mDecoderState.getActivitySummary().contains("Traffic Channel"));
    }

    @Test
    public void trafficChannelIsTornDownWithoutACall()
    {
        TetrapolDecoderState trafficState = new TetrapolDecoderState(null, true);
        trafficState.setDecoderStateListener(mEvents::add);
        trafficState.addDecodeEventListener(event -> {});
        trafficState.start();
        mEvents.clear();
        trafficState.receive(voice(1000, true));
        trafficState.receive(new StuffingFrame(new CorrectedBinaryMessage(64), 5000, 0));
        assertTrue(mEvents.stream().noneMatch(event -> event.getEvent() == Event.END), mEvents.toString());
        trafficState.receive(new StuffingFrame(new CorrectedBinaryMessage(64), 12_000, 0));
        assertEquals(1, mEvents.stream().filter(event -> event.getEvent() == Event.END &&
            event.getState() == State.TEARDOWN).count(), mEvents.toString());

        //Once
        trafficState.receive(new StuffingFrame(new CorrectedBinaryMessage(64), 13_000, 0));
        assertEquals(1, mEvents.stream().filter(event -> event.getEvent() == Event.END).count());
    }

    @Test
    public void controlChannelStateIsntTornDown()
    {
        mDecoderState.receive(voice(1000, true));
        mDecoderState.receive(new StuffingFrame(new CorrectedBinaryMessage(64), 30_000, 0));
        assertTrue(mEvents.stream().noneMatch(event -> event.getEvent() == Event.END));
    }

    @Test
    public void callWithoutVoiceActivityEnds()
    {
        assertState(voice(1000, true), Event.CONTINUATION, State.CALL);
        assertState(new StuffingFrame(new CorrectedBinaryMessage(64), 10_000, 0), Event.CONTINUATION, State.ACTIVE);
    }

    /**
     * A traffic channel that the control channel assigned to an encrypted call reports the encrypted state, which keeps
     * the squelch closed.
     */
    @Test
    public void encryptedCallOnTrafficChannel()
    {
        Channel parent = new Channel("Control", Channel.ChannelType.STANDARD);
        parent.setDecodeConfiguration(new DecodeConfigTetrapol());
        TetrapolTrafficChannelManager manager = new TetrapolTrafficChannelManager(parent);
        manager.processChannelGrant(12, 104, true, new MutableIdentifierCollection(), 1000);
        mDecoderState = new TetrapolDecoderState(manager, true);
        mDecoderState.setCurrentChannel(TetrapolChannel.create(12, 104, null));
        mDecoderState.setDecoderStateListener(mEvents::add);
        mDecoderState.start();

        assertState(vch(CODOP_START_SPEECH, 1000), Event.START, State.ENCRYPTED);
        assertState(voice(1020, true), Event.CONTINUATION, State.ENCRYPTED);
        assertState(vch(CODOP_CHANNEL_FREE, 2000), Event.CONTINUATION, State.ACTIVE);

        manager.processChannelGrant(12, 104, false, new MutableIdentifierCollection(), 2500);
        assertState(voice(3000, true), Event.CONTINUATION, State.CALL);
    }
}
