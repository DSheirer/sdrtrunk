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
package io.github.dsheirer.module.decode.opensky;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class OpenSkyDecoderTest
{
    private static final int SAMPLE_RATE = 50000;
    private static final int SLOT = OpenSkySlot.LENGTH;

    @Test
    void playlistAndChannelState() throws Exception
    {
        assertTrue(DecoderType.getSortedPrimaryDecoders().contains(DecoderType.OPENSKY));
        assertTrue(DecoderType.OPENSKY.providesBitstream());
        assertEquals(Protocol.OPENSKY, DecoderType.OPENSKY.getProtocol());
        var config = DecoderFactory.getDecodeConfiguration(DecoderType.OPENSKY);
        assertInstanceOf(DecodeConfigOpenSky.class, DecoderFactory.copy(config));
        var mapper = new XmlMapper();
        var restored = mapper.readValue(mapper.writeValueAsString(config), DecodeConfiguration.class);
        assertInstanceOf(DecodeConfigOpenSky.class, restored);
        assertEquals(4, restored.getTimeslotCount());
        assertArrayEquals(new int[]{1, 2, 3, 4}, restored.getTimeslots());
        Channel channel = new Channel("OpenSky");
        channel.setDecodeConfiguration(restored);
        var modules = DecoderFactory.getPrimaryModules(null, channel, new AliasModel(), new Settings(), null, null);
        assertEquals(4, modules.stream().filter(OpenSkyDecoderState.class::isInstance).count());
        assertEquals(4, modules.stream().filter(OpenSkyAudioModule.class::isInstance).count());
        assertTrue(modules.stream().dropWhile(module -> !(module instanceof OpenSkyAudioModule))
            .noneMatch(OpenSkyDecoderState.class::isInstance), "The audio modules follow the decoder states");
        OpenSkyDecoder decoder = modules.stream().filter(OpenSkyDecoder.class::isInstance)
            .map(OpenSkyDecoder.class::cast).findFirst().orElseThrow();
        OpenSkyDecoderState state = modules.stream().filter(OpenSkyDecoderState.class::isInstance)
            .map(OpenSkyDecoderState.class::cast).findFirst().orElseThrow();
        List<DecoderStateEvent> events = new ArrayList<>();
        state.setDecoderStateListener(events::add);
        state.addDecodeEventListener(event -> fail("Unexpected decode event " + event));
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.setSampleRate(SAMPLE_RATE, false);
        int[] levels = OpenSkyTestSignal.join(OpenSkyTestSignal.random(100, 1), OpenSkyTestSignal.slots(4, 2),
            OpenSkyTestSignal.random(60, 3));
        feed(decoder, OpenSkyTestSignal.modulate(levels, SAMPLE_RATE, 0, 0));
        //Each slot sync sets the data state
        assertEquals(4, events.size());
        assertTrue(events.stream().allMatch(e -> e.getState() == State.DATA));

        assertEquals(4, messages.size());

        for(int x = 0; x < messages.size(); x++)
        {
            OpenSkyMessage message = assertInstanceOf(OpenSkyMessage.class, messages.get(x));
            String type = x % 2 == 0 ? "A" : "B";
            //Random slot content has no valid header
            assertEquals("OPENSKY SLOT " + type + " SF:?? HEADER NOT DECODED PACKET NOT DECODED MSG:" +
                OpenSkyTestSignal.hex(levels, 100 + x * SLOT), message.toString());
            assertEquals("Slot type " + type, new OpenSkyMessageFilter().getKeyExtractor().apply(message));
            assertTrue(DecoderFactory.getMessageFilters(modules).passes(message));
            assertTrue(message.isValid());
            assertEquals(message.getPacketTimeslot() + 1, message.getTimeslot());
            state.receive(message);
        }

        assertTrue(state.getActivitySummary().contains("Slot messages 4"), state.getActivitySummary());
    }

    @Test
    void decodesNoisySignalWithCarrierOffset()
    {
        OpenSkyDecoder decoder = new OpenSkyDecoder();
        List<IMessage> messages = new ArrayList<>();
        List<Long> corrections = new ArrayList<>();
        List<Float> symbols = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.setSourceEventListener(event -> corrections.add(event.getValue().longValue()));
        decoder.setSymbolListener(symbols::add);
        decoder.start();
        decoder.setSampleRate(SAMPLE_RATE, false);
        int[] levels = OpenSkyTestSignal.join(OpenSkyTestSignal.random(57, 4), OpenSkyTestSignal.slots(20, 5),
            OpenSkyTestSignal.random(60, 6));
        feed(decoder, OpenSkyTestSignal.modulate(levels, SAMPLE_RATE, -650, 0.12));
        List<OpenSkyMessage> slots = slots(messages);
        assertEquals(20, slots.size());
        int errors = 0;

        for(int x = 0; x < slots.size(); x++)
        {
            assertFalse(slots.get(x).isPredicted());

            for(int y = 0; y < SLOT; y++)
            {
                errors += slots.get(x).getLevel(y) != levels[57 + x * SLOT + y] ? 1 : 0;
            }
        }

        assertTrue(errors < 0.01 * 20 * SLOT, "Symbol errors " + errors);
        //The correction is the negative of the carrier offset
        assertEquals(20, corrections.size());
        assertTrue(corrections.stream().allMatch(c -> Math.abs(c - 650) < 100), corrections.toString());
        assertEquals(650, corrections.stream().mapToLong(Long::longValue).average().orElseThrow(), 40);
        //Every symbol is provided to the symbol view, on the four phases of the other 4-level FSK protocols
        assertEquals(levels.length, symbols.size(), 40);
        assertTrue(symbols.stream().allMatch(s -> Math.abs(s) <= (float)Math.PI));
    }

    @Test
    void ignoresNoise()
    {
        OpenSkyDecoder decoder = new OpenSkyDecoder();
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.setSampleRate(SAMPLE_RATE, false);
        feed(decoder, OpenSkyTestSignal.modulate(OpenSkyTestSignal.random(20000, 7), SAMPLE_RATE, 0, 0));
        feed(decoder, OpenSkyTestSignal.modulate(new int[20000], SAMPLE_RATE, 0, 20));
        assertTrue(messages.isEmpty());
    }

    @Test
    void continuesThroughMissedSyncAndReportsLostSymbols()
    {
        int[] slots = OpenSkyTestSignal.slots(6, 8);
        //Change every symbol of the third slot's sync, so that the slot starts where the second slot ended
        for(int x = 0; x < OpenSkySlot.SYNC_SPAN; x++)
        {
            slots[2 * SLOT + x] = (slots[2 * SLOT + x] + 2) % 4;
        }

        //And 13 extra symbols before the fifth slot
        int[] levels = OpenSkyTestSignal.join(OpenSkyTestSignal.random(40, 10), Arrays.copyOf(slots, 4 * SLOT),
            OpenSkyTestSignal.random(13, 11), Arrays.copyOfRange(slots, 4 * SLOT, 6 * SLOT),
            OpenSkyTestSignal.random(40, 12));
        OpenSkyDecoder decoder = new OpenSkyDecoder();
        List<IMessage> live = new ArrayList<>();
        List<ByteBuffer> buffers = new ArrayList<>();
        decoder.setMessageListener(live::add);
        decoder.setBufferListener(buffers::add);
        decoder.start();
        decoder.setSampleRate(SAMPLE_RATE, false);
        feed(decoder, OpenSkyTestSignal.modulate(levels, SAMPLE_RATE, 200, 0));
        decoder.stop();

        for(List<IMessage> messages : List.of(live, replay(buffers)))
        {
            List<OpenSkyMessage> slotMessages = slots(messages);
            assertEquals(6, slotMessages.size(), messages.toString());
            assertTrue(slotMessages.get(2).isPredicted());
            assertFalse(slotMessages.get(2).isValid());
            assertTrue(slotMessages.get(2).toString().contains(" NO SYNC "));
            assertEquals(OpenSkyTestSignal.hex(slots, 2 * SLOT), slotMessages.get(2).getHex());
            //The fourth slot ended where the extra symbols started, and the next slot's sync replaced the slot that
            //started there
            SyncLossMessage loss = assertInstanceOf(SyncLossMessage.class, messages.get(4), messages.stream().map(m -> m.getClass().getSimpleName() + (m instanceof SyncLossMessage s ? s.getBitsProcessed() : "")).toList().toString());
            assertEquals(26, loss.getBitsProcessed());

            for(int x : new int[]{0, 1, 3, 4, 5})
            {
                assertFalse(slotMessages.get(x).isPredicted());
                assertEquals(0, slotMessages.get(x).getSyncErrors());
                assertEquals(OpenSkyTestSignal.hex(slots, x * SLOT), slotMessages.get(x).getHex());
            }
        }

        //Every symbol is recorded, so that the recording's timing is preserved
        assertEquals(levels.length / 4, buffers.stream().mapToInt(ByteBuffer::remaining).sum(), 2);
    }

    @Test
    void timestampsAdvanceAcrossChunksOfOneBuffer()
    {
        OpenSkyDecoder decoder = new OpenSkyDecoder();
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.setSampleRate(SAMPLE_RATE, false);
        ComplexSamples samples = OpenSkyTestSignal.modulate(OpenSkyTestSignal.join(OpenSkyTestSignal.random(50, 16),
            OpenSkyTestSignal.slots(6, 17), OpenSkyTestSignal.random(60, 18)), SAMPLE_RATE, 0, 0);

        //Chunks of a recording block all have the block's timestamp
        for(int x = 0; x < samples.i().length; x += 317)
        {
            int end = Math.min(samples.i().length, x + 317);
            decoder.getComplexSamplesListener().receive(new ComplexSamples(Arrays.copyOfRange(samples.i(), x, end),
                Arrays.copyOfRange(samples.q(), x, end), 5000));
        }

        List<OpenSkyMessage> slots = slots(messages);
        assertEquals(6, slots.size());

        for(int x = 1; x < slots.size(); x++)
        {
            assertEquals(29.17, slots.get(x).getTimestamp() - slots.get(x - 1).getTimestamp(), 1.5);
        }
    }

    @Test
    void bitstreamFramerFindsSlots()
    {
        int[] levels = OpenSkyTestSignal.join(OpenSkyTestSignal.random(33, 13), OpenSkyTestSignal.slots(5, 14),
            OpenSkyTestSignal.random(OpenSkySlot.SYNC_SPAN, 15));
        //A sync symbol error in the second slot
        levels[33 + SLOT + 7] = (levels[33 + SLOT + 7] + 1) % 4;
        List<IMessage> messages = new ArrayList<>();
        OpenSkyBitstreamFramer framer = new OpenSkyBitstreamFramer(messages::add, 0);
        Arrays.stream(levels).forEach(level -> framer.receive(OpenSkySlot.toDibit(level)));
        List<OpenSkyMessage> slots = slots(messages);
        assertEquals(5, slots.size());
        assertEquals(5, messages.size(), "No sync loss");
        assertEquals(1, slots.get(1).getSyncErrors());

        for(int x = 0; x < 5; x++)
        {
            assertEquals(OpenSkyTestSignal.hex(levels, 33 + x * SLOT), slots.get(x).getHex());
        }
    }

    @Test
    void dibitConversion()
    {
        for(int level = 0; level < 4; level++)
        {
            assertEquals(level, OpenSkySlot.toLevel(OpenSkySlot.toDibit(level)));
        }

        //Frequency order matches the other 4-level FSK protocols
        assertEquals(Dibit.D11_MINUS_3, OpenSkySlot.toDibit(0));
        assertEquals(Dibit.D01_PLUS_3, OpenSkySlot.toDibit(3));
    }

    private static List<OpenSkyMessage> slots(List<IMessage> messages)
    {
        return messages.stream().filter(OpenSkyMessage.class::isInstance).map(OpenSkyMessage.class::cast).toList();
    }

    private static List<IMessage> replay(List<ByteBuffer> buffers)
    {
        List<IMessage> messages = new ArrayList<>();
        OpenSkyBitstreamFramer framer = new OpenSkyBitstreamFramer(messages::add, 0);

        for(ByteBuffer buffer : buffers)
        {
            for(int x = 0; x < buffer.limit(); x++)
            {
                for(int y = 0; y < 4; y++)
                {
                    framer.receive(Dibit.parse(buffer.get(x), y));
                }
            }
        }

        return messages;
    }

    private static void feed(OpenSkyDecoder decoder, ComplexSamples samples)
    {
        for(int x = 0; x < samples.i().length; x += 317)
        {
            int end = Math.min(samples.i().length, x + 317);
            decoder.getComplexSamplesListener().receive(new ComplexSamples(Arrays.copyOfRange(samples.i(), x, end),
                Arrays.copyOfRange(samples.q(), x, end), x * 1000L / SAMPLE_RATE));
        }
    }
}
