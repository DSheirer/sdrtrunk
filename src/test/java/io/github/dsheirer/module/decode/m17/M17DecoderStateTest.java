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

package io.github.dsheirer.module.decode.m17;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.m17.audio.M17AudioModule;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * M17 decoder state events and audio
 */
public class M17DecoderStateTest
{
    private static final byte[] NO_META = new byte[14];
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private final List<DecoderStateEvent> mStateEvents = new ArrayList<>();

    private M17DecoderState process(List<IMessage> messages)
    {
        M17DecoderState state = new M17DecoderState();
        state.addDecodeEventListener(mEvents::add);
        state.setDecoderStateListener(mStateEvents::add);
        messages.forEach(state::receive);
        return state;
    }

    private static List<AudioSegment> audio(List<IMessage> messages)
    {
        List<AudioSegment> segments = new ArrayList<>();
        M17AudioModule module = new M17AudioModule(new AliasList("test"));
        module.setAudioSegmentListener(segments::add);
        messages.forEach(module::receive);
        module.stop();
        return segments;
    }

    private static int samples(AudioSegment segment)
    {
        return segment.getAudioBuffers().stream().mapToInt(buffer -> buffer.length).sum();
    }

    @Test
    void voiceCall()
    {
        List<IMessage> messages = M17DecoderTest.replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE | 3 << 7, NO_META), 25, 1));
        M17DecoderState state = process(messages);
        assertEquals(1, mEvents.stream().distinct().count());
        IDecodeEvent call = mEvents.getFirst();
        assertEquals(DecodeEventType.CALL, call.getEventType());
        assertEquals("W1AW", call.getIdentifierCollection().getFromIdentifier().getValue());
        assertEquals("@ALL", call.getIdentifierCollection().getToIdentifier().getValue());
        assertEquals(1000, call.getTimeEnd() - call.getTimeStart(), 2);
        assertTrue(call.getDetails().contains("CAN:3"));
        assertTrue(mStateEvents.stream().anyMatch(e -> e.getState() == State.CALL));
        assertEquals(DecoderStateEvent.Event.END, mStateEvents.getLast().getEvent());
        assertFalse(state.getIdentifierCollection().getIdentifiers().stream()
            .anyMatch(i -> i.getIdentifierClass() == IdentifierClass.USER));
        assertTrue(state.getActivitySummary().contains("W1AW"));

        List<AudioSegment> segments = audio(messages);
        assertEquals(1, segments.size());
        assertEquals(25 * 320, samples(segments.getFirst()));
        assertTrue(segments.getFirst().isComplete());
    }

    @Test
    void lateEntryAudioIsKept()
    {
        List<IMessage> messages = M17DecoderTest.replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE_DATA, NO_META), 20, 1).skipBits(384 * 4 + 100));
        process(messages);
        assertEquals(DecodeEventType.CALL, mEvents.getFirst().getEventType());
        List<AudioSegment> segments = audio(messages);
        assertEquals(1, segments.size());
        assertEquals(17 * 320, samples(segments.getFirst()), "includes the frames ahead of the link setup");
    }

    @Test
    void encryptedCallHasNoAudio()
    {
        List<IMessage> messages = M17DecoderTest.replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE | 1 << 3, NO_META), 10, 1));
        process(messages);
        assertEquals(DecodeEventType.CALL_ENCRYPTED, mEvents.getFirst().getEventType());
        assertTrue(mStateEvents.stream().anyMatch(e -> e.getState() == State.ENCRYPTED));
        assertTrue(audio(messages).isEmpty());
    }

    @Test
    void smsAndPositionEvents()
    {
        process(M17DecoderTest.replay(M17TestSignal.packet(M17TestSignal.linkSetup("N0CALL", "W1AW",
            M17TestSignal.PACKET, NO_META), M17TestSignal.sms("Hello"))));
        assertEquals(1, mEvents.size());
        assertEquals(DecodeEventType.SMS, mEvents.getFirst().getEventType());
        assertEquals("Hello", mEvents.getFirst().getDetails());
        assertEquals("W1AW", mEvents.getFirst().getIdentifierCollection().getFromIdentifier().getValue());

        mEvents.clear();
        byte[] meta = HexFormat.of().parseHex("11F10E400000C0000004B0078000");
        process(M17DecoderTest.replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE | 1 << 5, meta), 14, 1)));
        List<IDecodeEvent> positions = mEvents.stream().filter(PlottableDecodeEvent.class::isInstance).toList();
        assertEquals(1, positions.size());
        assertEquals(45.0, ((PlottableDecodeEvent)positions.getFirst()).getLocation().getLatitude(), 0.001);
    }
}
