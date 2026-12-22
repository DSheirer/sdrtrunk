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

package io.github.dsheirer.module.decode.dstar;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport.DecoderUnderTest;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dstar.audio.DSTARCallSequenceRecorder;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.PositionData;
import io.github.dsheirer.module.decode.dstar.message.TextMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleFunction;
import org.junit.jupiter.api.Test;

/**
 * D-STAR decoder, from generated GMSK samples and from bits, through to the messages.
 */
public class DSTARDecoderTest
{
    private static final int BUFFER = 2048;

    private record Result(List<IMessage> messages, List<Float> symbols, List<Long> corrections)
    {
        <T extends IMessage> List<T> get(Class<T> type)
        {
            return messages.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    private static Result decode(float[][] signal, double sampleRate)
    {
        Result result = new Result(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        DSTARDecoder decoder = new DSTARDecoder(new DecodeConfigDSTAR());
        decoder.setMessageListener(result.messages()::add);
        decoder.setSymbolListener(result.symbols()::add);
        decoder.setSourceEventListener(event -> result.corrections().add(event.getValue().longValue()));
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(sampleRate));
        decoder.start();

        for(int x = 0; x + BUFFER <= signal[0].length; x += BUFFER)
        {
            decoder.receive(new ComplexSamples(Arrays.copyOfRange(signal[0], x, x + BUFFER),
                Arrays.copyOfRange(signal[1], x, x + BUFFER), 1_000_000 + (long)(x * 1000.0 / sampleRate)));
        }

        decoder.stop();
        return result;
    }

    private static Result decodeBits(List<Boolean> bits)
    {
        Result result = new Result(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        DSTARMessageProcessor processor = new DSTARMessageProcessor();
        processor.setMessageListener(result.messages()::add);
        DSTARMessageFramer framer = new DSTARMessageFramer(processor);
        framer.setTimestamp(1_000_000);
        bits.forEach(framer::processWithHardSyncDetection);
        return result;
    }

    private static List<Boolean> join(List<Boolean> first, List<Boolean> second)
    {
        List<Boolean> bits = new ArrayList<>(first);
        bits.addAll(second);
        return bits;
    }

    private static void assertTransmission(String label, Result result)
    {
        List<HeaderMessage> headers = result.get(HeaderMessage.class);
        assertEquals(1, headers.size(), label + " headers " + headers);
        HeaderMessage header = headers.getFirst();
        assertTrue(header.isValid(), label + " header");
        assertEquals("W1AW", header.getSource().getValue());
        assertEquals("ID52", header.getSourceSuffix());
        assertEquals("CQCQCQ", header.getDestination().getValue());
        assertEquals("N0CALL B", header.getDepartureRepeater());
        assertEquals("N0CALL G", header.getDestinationRepeater());
        assertTrue(header.isRepeater());

        List<VoiceFrame> voice = result.get(VoiceFrame.class);
        assertEquals(DSTARTestSignal.FRAMES + 1, voice.size(), label + " voice frames");
        assertEquals(List.of(DSTARTestSignal.TEXT), result.get(TextMessage.class).stream().map(TextMessage::getText)
            .distinct().toList(), label);
        assertTrue(result.get(PositionData.class).stream().allMatch(PositionData::hasLocation), label + " position");
        PositionData position = result.get(PositionData.class).getFirst();
        assertEquals(41.77533, position.getLocation().getLatitude(), 0.0001);
        assertEquals(-90.20567, position.getLocation().getLongitude(), 0.0001);
        assertEquals(1, result.get(EndOfTransmission.class).size(), label + " end");
    }

    private static void assertVoice(Result result)
    {
        List<VoiceFrame> voice = result.get(VoiceFrame.class);

        for(int x = 0; x < voice.size(); x++)
        {
            assertArrayEquals(DSTARTestSignal.audioFrame(x), voice.get(x).getAudioFrame(), "voice frame " + x);
        }
    }

    @Test
    void decodesBasebandAtEachRateOffsetAndPolarity()
    {
        for(double rate : new double[]{24000, 25000, 50000, 100000})
        {
            for(double offset : new double[]{-600, 0, 600})
            {
                for(boolean inverted : new boolean[]{false, true})
                {
                    String label = rate + " Hz offset " + offset + " inverted " + inverted;
                    Result result = decode(DSTARTestSignal.modulate(DSTARTestSignal.transmission(), rate, offset,
                        0.05, inverted), rate);
                    assertTransmission(label, result);
                    assertVoice(result);

                    //Frequency corrections oppose the offset
                    assertFalse(result.corrections().isEmpty(), label + " corrections");
                    result.corrections().forEach(correction -> assertEquals(-offset, correction, 120, label));
                }
            }
        }
    }

    /**
     * A weak signal, 10 dB above the noise in the 12.5 kHz channel, keeps synchronization with few bit errors.  The slow
     * data has no error correction, so a position is only accepted when its checksum is valid.
     */
    @Test
    void decodesWeakSignal()
    {
        Result result = decode(DSTARTestSignal.modulate(DSTARTestSignal.transmission(), 25000, 300, 0.316, false),
            25000);
        assertEquals(1, result.get(HeaderMessage.class).size());
        assertEquals("W1AW", result.get(HeaderMessage.class).getFirst().getSource().getValue());
        assertEquals(DSTARTestSignal.FRAMES + 1, result.get(VoiceFrame.class).size());
        assertEquals(1, result.get(EndOfTransmission.class).size());
        assertTrue(result.get(PositionData.class).stream().allMatch(p -> p.isValid() == p.hasLocation()));
        int errors = 0;
        List<VoiceFrame> voice = result.get(VoiceFrame.class);

        for(int x = 0; x < voice.size(); x++)
        {
            byte[] expected = DSTARTestSignal.audioFrame(x);
            byte[] actual = voice.get(x).getAudioFrame();

            for(int y = 0; y < expected.length; y++)
            {
                errors += Integer.bitCount((expected[y] ^ actual[y]) & 0xFF);
            }
        }

        double rate = errors / (voice.size() * 72.0);
        assertTrue(rate < 0.002, "bit error rate " + rate);
    }

    @Test
    void symbolViewShowsTwoLevelsInRange()
    {
        Result result = decode(DSTARTestSignal.modulate(DSTARTestSignal.transmission(), 25000, 0, 0.01, false), 25000);
        assertTrue(result.symbols().stream().allMatch(symbol -> Math.abs(symbol) <= (float)Math.PI));
        //During the transmission, which starts after a half second of noise
        List<Float> symbols = result.symbols().subList(4000, 10000);
        assertEquals(Math.PI / 2, symbols.stream().mapToDouble(Math::abs).average().orElseThrow(), 0.1);
        assertTrue(symbols.stream().allMatch(symbol -> Math.abs(symbol) > 0.3), "open eye");
    }

    @Test
    void decodesBitsOfEitherPolarity()
    {
        List<Boolean> bits = join(join(DSTARTestSignal.noise(3000, 1), DSTARTestSignal.transmission()),
            DSTARTestSignal.noise(3000, 2));
        assertTransmission("bits", decodeBits(bits));
        Result inverted = decodeBits(bits.stream().map(bit -> !bit).toList());
        assertTransmission("inverted bits", inverted);
        assertVoice(inverted);
    }

    /**
     * Without the header, the framer joins at the first data sync, and the source is known from the slow data header.
     */
    @Test
    void joinsTransmissionInProgress()
    {
        List<Boolean> transmission = DSTARTestSignal.transmission();
        Result result = decodeBits(join(DSTARTestSignal.noise(500, 3),
            transmission.subList(1200, transmission.size())));
        List<HeaderMessage> headers = result.get(HeaderMessage.class);
        assertEquals(1, headers.size());
        assertTrue(headers.getFirst().isSlowData());
        assertEquals("W1AW", headers.getFirst().getSource().getValue());
        //Joins at the data sync of frame 21
        assertArrayEquals(DSTARTestSignal.audioFrame(21), result.get(VoiceFrame.class).getFirst().getAudioFrame());
        assertEquals(DSTARTestSignal.FRAMES + 1 - 21, result.get(VoiceFrame.class).size());
    }

    /**
     * Frames realign after a bit is lost or repeated.
     */
    @Test
    void recoversFromBitSlip()
    {
        for(int slip : new int[]{-1, 1})
        {
            List<Boolean> bits = new ArrayList<>(DSTARTestSignal.transmission());

            if(slip < 0)
            {
                bits.remove(4000);
            }
            else
            {
                bits.add(4000, true);
            }

            List<VoiceFrame> voice = decodeBits(bits).get(VoiceFrame.class);
            assertEquals(DSTARTestSignal.FRAMES + 1, voice.size(), "slip " + slip);
            assertArrayEquals(DSTARTestSignal.audioFrame(DSTARTestSignal.FRAMES), voice.getLast().getAudioFrame());
        }
    }

    /**
     * Ten minutes of noise doesn't produce a transmission.
     */
    @Test
    void noiseDoesNotSynchronize()
    {
        Result bits = decodeBits(DSTARTestSignal.noise(4800 * 600, 4));
        assertTrue(bits.get(VoiceFrame.class).isEmpty() && bits.get(HeaderMessage.class).isEmpty());
        Result baseband = decode(DSTARTestSignal.modulate(List.of(true), 25000 * 60, 0, 1.0, false), 25000);
        assertTrue(baseband.get(VoiceFrame.class).isEmpty() && baseband.get(HeaderMessage.class).isEmpty());
    }

    @Test
    void decoderStateAndRecorderTrackTheCall()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        DSTARDecoderState state = new DSTARDecoderState();
        state.addDecodeEventListener(events::add);
        state.start();
        List<MBECallSequence> sequences = new ArrayList<>();
        DSTARCallSequenceRecorder recorder = new DSTARCallSequenceRecorder(new Settings(), 145_670_000, "A", "B")
        {
            @Override
            protected void writeCallSequence(MBECallSequence sequence)
            {
                sequences.add(sequence);
            }
        };

        for(IMessage message : decodeBits(DSTARTestSignal.transmission()).messages())
        {
            state.receive(message);
            recorder.receive(message);
        }

        List<IDecodeEvent> calls = events.stream().filter(e -> e.getEventType() == DecodeEventType.CALL).distinct()
            .toList();
        assertEquals(1, calls.size());
        assertTrue(calls.getFirst().getDetails().contains("TEXT:" + DSTARTestSignal.TEXT));
        assertTrue(calls.getFirst().getDetails().contains("RPT1:N0CALL B"));
        assertEquals(1, events.stream().filter(e -> e.getEventType() == DecodeEventType.GPS).count());
        assertEquals(1, sequences.size());
        assertEquals("W1AW", sequences.getFirst().getFromIdentifier());
        assertEquals("CQCQCQ", sequences.getFirst().getToIdentifier());
        assertEquals(DSTARTestSignal.FRAMES + 1, sequences.getFirst().getVoiceFrames().size());
    }

    @Test
    void factorySupportsTheDecoder()
    {
        assertTrue(DecoderFactory.getDecodeConfiguration(DecoderType.DSTAR) instanceof DecodeConfigDSTAR);
        assertTrue(DecoderFactory.copy(new DecodeConfigDSTAR()) instanceof DecodeConfigDSTAR);
        assertTrue(DecoderType.DSTAR.providesBitstream());
        assertEquals(4800, new DecodeConfigDSTAR().getBitRate());
    }

    private static DecoderUnderTest decoderUnderTest(List<String> output)
    {
        DSTARDecoder decoder = new DSTARDecoder(new DecodeConfigDSTAR());
        decoder.setMessageListener(message -> output.add("M" + message));
        decoder.setBufferListener(buffer -> output.add(ChannelFilterTestSupport.bytes(buffer)));
        decoder.setSymbolListener(symbol -> output.add("S" + symbol));
        decoder.start();
        return ChannelFilterTestSupport.of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
    }

    /**
     * The decoder skips its baseband filter only when the channelizer has applied it and there's no decimation.
     */
    @Test
    void basebandFilterFollowsTheChannelizer()
    {
        ChannelSpecification.ChannelFilter filter = new DecodeConfigDSTAR().getChannelSpecification()
            .getChannelFilter();
        DoubleFunction<float[][]> signal = rate -> DSTARTestSignal.modulate(DSTARTestSignal.transmission(), rate, 0,
            0.05, false);

        for(double rate : new double[]{filter.sampleRate(), 25000, 25600})
        {
            float[][] raw = ChannelFilterTestSupport.impair(signal.apply(rate), rate,
                ChannelFilterTestSupport.getInterfererOffset(filter, rate), 1.0, 0.05, 1);
            ChannelFilterTestSupport.assertEquivalentAtRate("D-STAR", DSTARDecoderTest::decoderUnderTest, raw, filter,
                rate);
        }

        float[][] raw = ChannelFilterTestSupport.impair(signal.apply(filter.sampleRate()), filter.sampleRate(), 6000,
            1.0, 0.05, 1);
        ChannelFilterTestSupport.assertUnflaggedEventRestoresFilter("D-STAR", DSTARDecoderTest::decoderUnderTest, raw,
            filter);
        ChannelFilterTestSupport.assertFlagIgnoredWhenDecimating("D-STAR", DSTARDecoderTest::decoderUnderTest,
            ChannelFilterTestSupport.impair(signal.apply(50000), 50000, 6000, 1.0, 0.05, 1), 50000);
        ChannelFilterTestSupport.assertUndecimatedRatesMatchDecoder("D-STAR", DSTARDecoderTest::decoderUnderTest,
            filter, signal);
    }
}
