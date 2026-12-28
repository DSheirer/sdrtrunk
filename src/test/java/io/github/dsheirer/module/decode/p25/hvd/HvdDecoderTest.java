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

package io.github.dsheirer.module.decode.p25.hvd;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.config.WithCallTimeout;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class HvdDecoderTest
{
    private static final String SYNC = "5575F5FF77FF";
    private static final String[] SLOTS = {"1".repeat(69), "123".repeat(23), "ABC".repeat(23), "F".repeat(69)};
    private static final String FRAME = SYNC + String.join("", SLOTS);

    @Test
    void playlistAndSyncState() throws Exception
    {
        assertTrue(DecoderType.getSortedPrimaryDecoders().contains(DecoderType.P25_HVD));
        assertEquals("P25 HVD", DecoderType.P25_HVD.getDisplayString());
        var config = DecoderFactory.getDecodeConfiguration(DecoderType.P25_HVD);
        assertInstanceOf(DecodeConfigP25HVD.class, CandidateFactory.createDecodeConfiguration("P25 HVD-SMR"));
        assertInstanceOf(DecodeConfigP25HVD.class, DecoderFactory.copy(config));
        var mapper = new XmlMapper();
        var restored = mapper.readValue(mapper.writeValueAsString(config), DecodeConfiguration.class);
        assertInstanceOf(DecodeConfigP25HVD.class, restored);
        assertEquals(1, restored.getTimeslotCount());
        assertEquals(5, assertInstanceOf(WithCallTimeout.class, restored).getCallTimeoutSeconds());
        assertTrue(DecoderType.P25_HVD.providesBitstream());
        Channel channel = new Channel("HVD");
        channel.setDecodeConfiguration(restored);
        var modules = DecoderFactory.getPrimaryModules(null, channel, new AliasModel(), null, null, null);
        var decoder = modules.stream().filter(HvdDecoder.class::isInstance).map(HvdDecoder.class::cast)
            .findFirst().orElseThrow();
        List<DecoderStateEvent> events = new ArrayList<>();
        var states = modules.stream().filter(HvdDecoderState.class::isInstance).map(HvdDecoderState.class::cast).toList();
        assertEquals(1, states.size());
        HvdDecoderState state = states.getFirst();
        state.setDecoderStateListener(events::add);
        state.addDecodeEventListener(event -> fail("Unexpected decode event " + event));
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(38400, true, "test"));
        feed(decoder, signal(SYNC + "00"));
        assertTrue(messages.isEmpty());
        assertTrue(events.isEmpty());
        decoder.reset();
        feed(decoder, signal(FRAME.repeat(2)));
        assertEquals(8, messages.size());
        for(int x = 0; x < messages.size(); x++)
        {
            int slot = x % 4 + 1;
            IMessage message = messages.get(x);
            assertEquals(0, message.getTimeslot());
            assertEquals(slot, assertInstanceOf(HvdMessage.class, message).getBlock());
            assertEquals("Block " + slot, new HvdMessageFilter().getKeyExtractor().apply(message));
            assertEquals("P25 HVD BLOCK " + slot + " **FEC FAILED** " + SLOTS[slot - 1], message.toString());
            assertTrue(DecoderFactory.getMessageFilters(modules).passes(message));
            state.receive(message);
        }
        //Neither a sync nor a slot that fails FEC keeps a traffic channel running
        assertTrue(events.isEmpty());
    }

    @Test
    void upstreamAndLocalFilteringProduceTheSameSlots()
    {
        HvdDecoder decoder = new HvdDecoder();
        decoder.start();
        ComplexSamples samples = signal(FRAME.repeat(3) + "0".repeat(30));
        List<String> messages = new ArrayList<>();
        decoder.setMessageListener(m -> messages.add(m.toString()));
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(38400));
        feed(decoder, samples);
        assertEquals(12, messages.size());
        var expected = List.copyOf(messages);
        messages.clear();
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(38400, true, "filtered"));
        float[] taps = DecodeConfigP25HVD.FILTER.getTaps(38400);
        feed(decoder, new ComplexSamples(FilterFactory.getRealFilter(taps).filter(samples.i()),
            FilterFactory.getRealFilter(taps).filter(samples.q()), 0));
        assertEquals(expected, messages);
        decoder.reset();
        messages.clear();
        feed(decoder, signal("0123456789ABCDEF".repeat(100)));
        assertTrue(messages.isEmpty());
    }

    @Test
    void recordedBitstreamHasTheSameSlots()
    {
        String hex = "0F".repeat(40) + HvdTestSignal.randomFrames(3, 1) + "C3".repeat(100) +
            HvdTestSignal.randomFrames(4, 2) + "3C".repeat(50);
        HvdDecoder decoder = new HvdDecoder();
        List<IMessage> live = new ArrayList<>();
        List<ByteBuffer> buffers = new ArrayList<>();
        decoder.setMessageListener(live::add);
        decoder.setBufferListener(buffers::add);
        decoder.start();
        decoder.setSampleRate(38400, true);
        feed(decoder, HvdTestSignal.modulate(hex, 38400, 9600, 300, 0.05));
        decoder.stop();
        assertEquals(28, slots(live).size());
        assertEquals(slots(live), slots(replay(buffers)));
        //Every symbol is recorded, so that the recording's timing is preserved
        assertEquals(hex.length() / 2, buffers.stream().mapToInt(ByteBuffer::remaining).sum(), 2);
    }

    @Test
    void reportsMissedFramesAndSyncErrors()
    {
        String frames = HvdTestSignal.randomFrames(5, 3);
        int length = frames.length() / 5;
        //Replace the third frame's sync, and put one bit error in the fourth frame's sync
        String hex = frames.substring(0, 2 * length) + "0".repeat(12) + frames.substring(2 * length + 12, 3 * length) +
            "4" + frames.substring(3 * length + 1) + "00";
        HvdDecoder decoder = new HvdDecoder();
        List<IMessage> live = new ArrayList<>();
        List<ByteBuffer> buffers = new ArrayList<>();
        decoder.setMessageListener(live::add);
        decoder.setBufferListener(buffers::add);
        decoder.start();
        decoder.setSampleRate(38400, true);
        feed(decoder, HvdTestSignal.modulate(hex, 38400, 9600, 0, 0));
        decoder.stop();

        for(List<IMessage> messages: List.of(live, replay(buffers)))
        {
            assertEquals(16, slots(messages).size());
            SyncLossMessage loss = assertInstanceOf(SyncLossMessage.class, messages.get(8));
            assertEquals(1152, loss.getBitsProcessed());
            assertEquals(0, ((HvdMessage)messages.get(7)).getSyncErrors());
            assertEquals(1, ((HvdMessage)messages.get(9)).getSyncErrors());
        }
    }

    @Test
    void followsSymbolClockSlips()
    {
        String[] frames = new String[7];
        for(int x = 0; x < frames.length; x++)
        {
            frames[x] = symbols(HvdTestSignal.randomFrames(1, 10 + x));
        }
        //An extra symbol before the second frame, a symbol dropped from the end of the third frame, and an extra symbol
        //before the fifth frame that also has a sync bit error. The sixth frame has 5 sync bit errors without a slip.
        String weak = "33333" + frames[5].substring(5);
        String symbols = frames[0] + "0" + frames[1] + frames[2].substring(0, 575) + frames[3] + "2" +
            "0" + frames[4].substring(1) + weak + frames[6];
        List<IMessage> messages = new ArrayList<>();
        HvdBitstreamFramer framer = new HvdBitstreamFramer(messages::add, 0);
        symbols.chars().forEach(c -> framer.receive(DIBITS[c - '0']));
        List<String> expected = new ArrayList<>();
        for(String frame: new String[]{frames[0], frames[1], frames[2].substring(0, 575) + "1", frames[3], frames[4],
            frames[5], frames[6]})
        {
            for(int slot = 0; slot < 4; slot++)
            {
                expected.add(frame.substring(24 + 138 * slot, 162 + 138 * slot));
            }
        }
        assertEquals(expected, slots(messages).stream().map(HvdDecoderTest::symbols).toList());
        assertTrue(messages.stream().allMatch(HvdMessage.class::isInstance), "No sync loss");
    }

    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};

    /** Converts hex digits to a digit 0-3 for each symbol */
    private static String symbols(String hex)
    {
        StringBuilder sb = new StringBuilder();
        hex.chars().map(c -> Character.digit(c, 16)).forEach(v -> sb.append(v >> 2).append(v & 3));
        return sb.toString();
    }

    @Test
    void decodesNoisySignal()
    {
        HvdDecoder decoder = new HvdDecoder();
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.setSampleRate(50000, false);
        String hex = HvdTestSignal.randomFrames(20, 4);
        feed(decoder, HvdTestSignal.modulate(hex + "0".repeat(40), 50000, 9600, -700, 0.25));
        List<String> slots = slots(messages);
        assertEquals(80, slots.size());
        int errors = 0;
        for(int x = 0; x < 80; x++)
        {
            String expected = hex.substring(x / 4 * 288 + 12 + x % 4 * 69, x / 4 * 288 + 81 + x % 4 * 69);
            for(int y = 0; y < 69; y++)
            {
                errors += Integer.bitCount(Character.digit(expected.charAt(y), 16) ^
                    Character.digit(slots.get(x).charAt(y), 16));
            }
        }
        assertTrue(errors < 0.05 * 80 * 276, "Bit errors " + errors);
    }

    @Test
    void ignoresNoise()
    {
        HvdDecoder decoder = new HvdDecoder();
        List<IMessage> messages = new ArrayList<>();
        decoder.setMessageListener(messages::add);
        decoder.start();
        decoder.setSampleRate(38400, true);
        feed(decoder, HvdTestSignal.modulate("0".repeat(48000), 38400, 9600, 0, 50));
        assertTrue(messages.isEmpty());
    }

    @Test
    void providesSymbolsAndCarrierOffset()
    {
        HvdDecoder decoder = new HvdDecoder();
        List<Float> symbols = new ArrayList<>();
        List<Long> corrections = new ArrayList<>();
        decoder.setSymbolListener(symbols::add);
        decoder.setSourceEventListener(event -> corrections.add(event.getValue().longValue()));
        decoder.start();
        decoder.setSampleRate(38400, true);
        feed(decoder, HvdTestSignal.modulate(HvdTestSignal.randomFrames(3, 5) + "00", 38400, 9600, 510, 0));
        assertEquals(3, corrections.size());
        //The correction is the negative of the carrier offset
        assertTrue(corrections.stream().allMatch(c -> Math.abs(c + 510) < 20), corrections.toString());
        //Symbols of the last two frames are on the ideal phases with the offset removed
        for(float symbol: symbols.subList(symbols.size() - 1100, symbols.size() - 100))
        {
            assertEquals(0, Dibit.getError(symbol), 0.1);
        }
    }

    private static List<String> slots(List<IMessage> messages)
    {
        return messages.stream().filter(HvdMessage.class::isInstance).map(m -> ((HvdMessage)m).getHex()).toList();
    }

    private static List<IMessage> replay(List<ByteBuffer> buffers)
    {
        List<IMessage> messages = new ArrayList<>();
        HvdBitstreamFramer framer = new HvdBitstreamFramer(messages::add, 0);
        for(ByteBuffer buffer: buffers)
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

    private void feed(HvdDecoder decoder, ComplexSamples samples)
    {
        for(int x = 0; x < samples.i().length; x += 317)
        {
            int end = Math.min(samples.i().length, x + 317);
            decoder.getComplexSamplesListener().receive(new ComplexSamples(Arrays.copyOfRange(samples.i(), x, end),
                Arrays.copyOfRange(samples.q(), x, end), x * 1000L / 38400));
        }
    }

    //Four samples per symbol, with a reference symbol, carrier offset, and arbitrary initial phase.
    private ComplexSamples signal(String hex)
    {
        float[] i = new float[4 + 8 * hex.length()];
        float[] q = new float[i.length];
        double phase = 0.72;
        for(int x = 0; x < i.length; x++)
        {
            if(x >= 4 && x % 4 == 0)
            {
                int symbol = x / 4 - 1;
                int dibit = (Character.digit(hex.charAt(symbol / 2), 16) >> (symbol % 2 == 0 ? 2 : 0)) & 3;
                phase += Math.PI / 4 * new int[]{1, 3, -1, -3}[dibit];
            }
            double angle = phase + 2 * Math.PI * 510 * x / 38400;
            i[x] = (float)Math.cos(angle);
            q[x] = (float)Math.sin(angle);
        }
        return new ComplexSamples(i, q, 0);
    }
}
