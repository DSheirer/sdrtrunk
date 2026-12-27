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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.analyze.SignalAnalyzer;
import io.github.dsheirer.module.decode.m17.coding.M17CRC;
import io.github.dsheirer.module.decode.m17.coding.M17ChannelCoding;
import io.github.dsheirer.module.decode.m17.identifier.M17Address;
import io.github.dsheirer.module.decode.m17.message.BERTFrame;
import io.github.dsheirer.module.decode.m17.message.DataType;
import io.github.dsheirer.module.decode.m17.message.EncryptionType;
import io.github.dsheirer.module.decode.m17.message.EndOfTransmission;
import io.github.dsheirer.module.decode.m17.message.GNSSPosition;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.m17.message.M17Message;
import io.github.dsheirer.module.decode.m17.message.MetaText;
import io.github.dsheirer.module.decode.m17.message.Packet;
import io.github.dsheirer.module.decode.m17.message.PacketProtocol;
import io.github.dsheirer.module.decode.m17.message.StreamFrame;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * M17 decoder: channel coding vectors from the specification, hard decision replay as the message viewer does for .bits
 * recordings, and demodulation of synthetic baseband.
 */
public class M17DecoderTest
{
    private static final double RATE = 24000.0;
    private static final int CAN_3 = 3 << 7;
    private static final byte[] NO_META = new byte[14];
    private static final byte[] VOICE = M17TestSignal.linkSetup("@ALL", "W1AW", M17TestSignal.VOICE | CAN_3, NO_META);

    private static <T extends IMessage> List<T> only(List<IMessage> messages, Class<T> type)
    {
        return messages.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static long validFrames(List<IMessage> messages)
    {
        return only(messages, StreamFrame.class).stream().filter(StreamFrame::isValid).count();
    }

    /**
     * Demodulates and decodes baseband
     */
    static List<IMessage> decode(float[][] iq, double sampleRate)
    {
        List<IMessage> messages = new ArrayList<>();
        M17Decoder decoder = new M17Decoder(new DecodeConfigM17());
        decoder.setMessageListener(messages::add);
        decoder.setSampleRate(sampleRate);
        decoder.start();
        M17TestSignal.send(iq, sampleRate, decoder);
        decoder.stop();
        return messages;
    }

    /**
     * Decodes symbol decisions, as the message viewer does for a .bits recording
     */
    static List<IMessage> replay(M17TestSignal... signals)
    {
        List<IMessage> messages = new ArrayList<>();
        M17MessageProcessor processor = new M17MessageProcessor();
        processor.setMessageListener(messages::add);
        M17MessageFramer framer = new M17MessageFramer(processor);
        framer.setTimestamp(1_000_000L);
        Random random = new Random(7);

        for(M17TestSignal signal: signals)
        {
            for(Dibit dibit: signal.getDibits())
            {
                framer.processWithHardSyncDetection(dibit);
            }

            for(int x = 0; x < 300; x++)
            {
                framer.processWithHardSyncDetection(Dibit.values()[random.nextInt(4)]);
            }
        }

        return messages;
    }

    @Test
    void codingVectors()
    {
        assertEquals(0xFFFF, M17CRC.calculate(new byte[0], 0));
        assertEquals(0x206E, M17CRC.calculate("A".getBytes(StandardCharsets.US_ASCII), 1));
        assertEquals(0x772B, M17CRC.calculate("123456789".getBytes(StandardCharsets.US_ASCII), 9));
        int[][] interleaver = {{0, 0}, {1, 137}, {2, 90}, {3, 227}, {4, 180}, {9, 129}, {367, 47}};

        for(int[] pair: interleaver)
        {
            assertEquals(pair[1], M17ChannelCoding.interleave(pair[0]));
            assertEquals(pair[0], M17ChannelCoding.interleave(pair[1]));
        }

        //Checks the test encoder too: example code word from the specification
        assertEquals(0xD7880F, M17TestSignal.golay(0xD78));
        assertEquals(0x772B, M17TestSignal.crc("123456789".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void addresses()
    {
        assertEquals("AB1CD", M17Address.decode(0x9FDD51));
        assertEquals("@ALL", M17Address.decode(0xFFFFFFFFFFFFL));
        assertEquals("", M17Address.decode(0));
        assertEquals("#A", M17Address.decode(0xEE6B28000001L));
        assertEquals("W1AW/P", M17Address.decode(M17TestSignal.address("W1AW/P")));
        assertEquals("0xF46109000000", M17Address.decode(0xF46109000000L));
    }

    @Test
    void replayVoice()
    {
        List<IMessage> messages = replay(M17TestSignal.voice(VOICE, 20, 1));
        List<LinkSetup> linkSetups = only(messages, LinkSetup.class);
        assertEquals(1, linkSetups.size(), "the unchanged link setup isn't repeated from the LICH");
        LinkSetup linkSetup = linkSetups.getFirst();
        assertTrue(linkSetup.isValid());
        assertEquals("W1AW", linkSetup.getSource().getValue());
        assertEquals("@ALL", linkSetup.getDestination().getValue());
        assertEquals(3, linkSetup.getChannelAccessNumber());
        assertEquals(DataType.VOICE, linkSetup.getDataType());
        assertFalse(linkSetup.isEncrypted());
        List<StreamFrame> frames = only(messages, StreamFrame.class);
        assertEquals(20, frames.size());
        Random random = new Random(1);

        for(int x = 0; x < 20; x++)
        {
            StreamFrame frame = frames.get(x);
            byte[] expected = new byte[16];
            random.nextBytes(expected);
            assertTrue(frame.isValid() && frame.hasAudio());
            assertEquals(x, frame.getFrameNumber());
            assertArrayEquals(expected, frame.getPayload());
            assertEquals(x == 19, frame.isEndOfStream());
            assertEquals(0, frame.getMessage().getCorrectedBitCount());
        }

        assertEquals(40 * 19, frames.getLast().getTimestamp() - frames.getFirst().getTimestamp(), 1);
    }

    @Test
    void replayLateEntry()
    {
        //Starts within the third stream frame, so the link setup comes from the LICH of the next six
        List<IMessage> messages = replay(M17TestSignal.voice(VOICE, 20, 1).skipBits(384 * 4 + 100));
        List<LinkSetup> linkSetups = only(messages, LinkSetup.class);
        assertEquals(1, linkSetups.size());
        assertTrue(linkSetups.getFirst().isLateEntry());
        assertEquals("W1AW", linkSetups.getFirst().getSource().getValue());
        List<StreamFrame> frames = only(messages, StreamFrame.class);
        assertEquals(17, frames.size());
        assertNull(frames.get(4).getLinkSetup());
        assertNotNull(frames.get(5).getLinkSetup());
    }

    @Test
    void linkSetupWithDamagedSyncIsRecovered()
    {
        List<IMessage> messages = replay(M17TestSignal.voice(VOICE, 10, 1).invertBits(384, 16));
        List<LinkSetup> linkSetups = only(messages, LinkSetup.class);
        assertEquals(1, linkSetups.size());
        assertFalse(linkSetups.getFirst().isLateEntry());
        List<StreamFrame> frames = only(messages, StreamFrame.class);
        assertEquals(10, frames.size());
        assertNotNull(frames.getFirst().getLinkSetup());
        assertTrue(messages.indexOf(linkSetups.getFirst()) < messages.indexOf(frames.getFirst()));
    }

    @Test
    void packetWithoutLinkSetup()
    {
        byte[] linkSetup = M17TestSignal.linkSetup("N0CALL", "W1AW", M17TestSignal.PACKET, NO_META);
        List<Packet> packets = only(replay(M17TestSignal.packet(linkSetup, M17TestSignal.sms("Hello"))
            .skipBits(384 + 150)), Packet.class);
        assertEquals("Hello", packets.getFirst().getText());
        assertNull(packets.getFirst().getLinkSetup());
    }

    @Test
    void replayDamagedSyncsAndFrame()
    {
        //Half of one sync, all of another sync, and all of a frame's payload
        M17TestSignal signal = M17TestSignal.voice(VOICE, 40, 1);
        signal.invertBits(384 * 10, 8).invertBits(384 * 20, 16).invertBits(384 * 30 + 16, 368);
        List<IMessage> messages = replay(signal);
        assertEquals(40, only(messages, StreamFrame.class).size());
        assertEquals(39, validFrames(messages));
        assertTrue(only(messages, EndOfTransmission.class).isEmpty());
    }

    @Test
    void consecutiveTransmissions()
    {
        byte[] second = M17TestSignal.linkSetup("N0CALL", "K1ABC", M17TestSignal.VOICE, NO_META);
        List<IMessage> messages = replay(M17TestSignal.voice(VOICE, 8, 1), M17TestSignal.voice(second, 8, 2));
        assertEquals(List.of("W1AW", "K1ABC"), only(messages, LinkSetup.class).stream()
            .map(l -> l.getSource().getValue()).toList());
        assertEquals(16, validFrames(messages));
    }

    @Test
    void missingFinalFrameIsAnEndOfTransmission()
    {
        M17TestSignal signal = new M17TestSignal().preamble().linkSetupFrame(VOICE);

        for(int x = 0; x < 4; x++)
        {
            signal.streamFrame(VOICE, x, x, false, new byte[16]);
        }

        List<IMessage> messages = replay(signal.endOfTransmission());
        assertEquals(1, only(messages, EndOfTransmission.class).size());
        assertEquals(4, only(messages, StreamFrame.class).size());
    }

    @Test
    void textMessageAcrossSuperframes()
    {
        String text = "Text split across blocks \u00e9";
        M17TestSignal signal = new M17TestSignal().preamble();
        int frame = 0;

        for(int block = 0; block < 3; block++)
        {
            byte[] linkSetup = M17TestSignal.linkSetup("@ALL", "W1AW", M17TestSignal.VOICE,
                M17TestSignal.textBlock(text, block, 3));

            if(block == 0)
            {
                signal.linkSetupFrame(linkSetup);
            }

            for(int x = 0; x < 6; x++)
            {
                signal.streamFrame(linkSetup, x, frame++, frame == 18, new byte[16]);
            }
        }

        List<MetaText> texts = only(replay(signal.endOfTransmission()), MetaText.class);
        assertEquals(1, texts.size());
        assertEquals(text, texts.getFirst().getText());
    }

    @Test
    void smsPacket()
    {
        String text = "A message that needs three packet frames to send, 73 \u00e9";
        byte[] linkSetup = M17TestSignal.linkSetup("N0CALL", "W1AW", M17TestSignal.PACKET, NO_META);
        List<IMessage> messages = replay(M17TestSignal.packet(linkSetup, M17TestSignal.sms(text)));
        List<Packet> packets = only(messages, Packet.class);
        assertEquals(1, packets.size());
        assertTrue(packets.getFirst().isValid());
        assertEquals(PacketProtocol.SMS, packets.getFirst().getPacketProtocol());
        assertEquals(text, packets.getFirst().getText());
        assertEquals("W1AW", packets.getFirst().getLinkSetup().getSource().getValue());
        assertTrue(messages.stream().filter(M17Message.class::isInstance).allMatch(IMessage::isValid));
    }

    @Test
    void encryptedAndSignedLinkSetups()
    {
        LinkSetup aes = only(replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE | 2 << 3 | 2 << 5, NO_META), 3, 1)), LinkSetup.class).getFirst();
        assertEquals(EncryptionType.AES, aes.getEncryptionType());
        assertEquals("AES-256", aes.getEncryptionDescription());

        byte[] signed = M17TestSignal.linkSetup("@ALL", "W1AW", M17TestSignal.VOICE | 1 << 11, NO_META);
        M17TestSignal signal = new M17TestSignal().preamble().linkSetupFrame(signed);
        int[] frameNumbers = {0, 1, 0x7FFC, 0x7FFD, 0x7FFE, 0x7FFF};

        for(int x = 0; x < frameNumbers.length; x++)
        {
            signal.streamFrame(signed, x, frameNumbers[x], x == 5, new byte[16]);
        }

        List<StreamFrame> frames = only(replay(signal.endOfTransmission()), StreamFrame.class);
        assertEquals(List.of(true, true, false, false, false, false),
            frames.stream().map(StreamFrame::hasAudio).toList(), "signature frames aren't voice");
    }

    @Test
    void position()
    {
        //Mobile, all fields valid, bearing 270, 45 N 90 W, 100 m, 60 kph
        byte[] meta = HexFormat.of().parseHex("11F10E" + "400000" + "C00000" + "04B0" + "0780" + "00");
        GNSSPosition position = only(replay(M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW",
            M17TestSignal.VOICE | 1 << 5, meta), 3, 1)), LinkSetup.class).getFirst().getPosition();
        assertTrue(position.isPositionValid());
        assertEquals("MOBILE", position.getStationType());
        assertEquals(270, position.getBearing());
        assertEquals(45.0, position.getLatitude(), 0.0001);
        assertEquals(-90.0, position.getLongitude(), 0.0001);
        assertEquals(100.0, position.getAltitude(), 0.01);
        assertEquals(60.0, position.getSpeed(), 0.01);
    }

    @Test
    void demodulatesCarrierErrorDeviationErrorAndSampleRates()
    {
        M17TestSignal signal = M17TestSignal.voice(VOICE, 30, 1);

        for(double sampleRate: new double[]{RATE, 25000, 50000})
        {
            for(double offset: new double[]{-1000, 0, 1000})
            {
                List<IMessage> messages = decode(signal.modulate(sampleRate, offset, 2400, 20, 1), sampleRate);
                assertEquals(30, validFrames(messages), "rate " + sampleRate + " offset " + offset);
                assertFalse(only(messages, LinkSetup.class).getFirst().isLateEntry());
            }

            for(double deviation: new double[]{2000, 2900})
            {
                assertEquals(30, validFrames(decode(signal.modulate(sampleRate, 300, deviation, 20, 2), sampleRate)),
                    "rate " + sampleRate + " deviation " + deviation);
            }
        }
    }

    @Test
    void demodulatesWithNoise()
    {
        M17TestSignal signal = M17TestSignal.voice(VOICE, 50, 1);
        long valid = 0;

        for(int seed = 0; seed < 4; seed++)
        {
            valid += validFrames(decode(signal.modulate(RATE, 200, 2400, 14, seed), RATE));
        }

        assertTrue(valid >= 180, "valid frames of 200: " + valid);
    }

    @Test
    void demodulatesPacketAndBERT()
    {
        byte[] linkSetup = M17TestSignal.linkSetup("N0CALL", "W1AW", M17TestSignal.PACKET, NO_META);
        List<Packet> packets = only(decode(M17TestSignal.packet(linkSetup, M17TestSignal.sms("Test"))
            .modulate(RATE, 0, 2400, 20, 1), RATE), Packet.class);
        assertEquals("Test", packets.getFirst().getText());

        List<BERTFrame> bert = only(decode(new M17TestSignal().preamble().bertFrames(20).endOfTransmission()
            .modulate(RATE, 0, 2400, 20, 1), RATE), BERTFrame.class);
        assertEquals(20, bert.stream().filter(BERTFrame::isValid).count());
    }

    @Test
    void noiseIsNotM17()
    {
        Random random = new Random(1);
        float[][] noise = new float[2][(int)RATE * 60];

        for(int x = 0; x < noise[0].length; x++)
        {
            noise[0][x] = (float)random.nextGaussian();
            noise[1][x] = (float)random.nextGaussian();
        }

        assertTrue(only(decode(noise, RATE), M17Message.class).isEmpty());
    }

    @Test
    void signalAnalyzerIdentifiesM17()
    {
        float[][] iq = M17TestSignal.voice(VOICE, 130, 1).modulate(25000, 150, 2400, 20, 1);
        int start = 25000 * 6 / 10;

        for(int x = 0; x < 2; x++)
        {
            iq[x] = Arrays.copyOfRange(iq[x], start, start + 25000 * 5);
        }

        SignalAnalyzer analyzer = new SignalAnalyzer(25000, 22500);
        M17TestSignal.send(iq, 25000, analyzer);
        analyzer.complete();
        AnalysisSnapshot snapshot = analyzer.getSnapshot();
        CandidateResult best = snapshot.candidates().getFirst();
        assertEquals("M17", best.name());
        assertTrue(best.score() > 0.95, "score " + best.score());
        assertEquals("3", best.detailValues().get("CAN"));
        assertEquals("Voice", best.detailValues().get("Channel Type"));
        assertTrue(snapshot.candidates().stream().skip(1).allMatch(c -> c.score() < 0.2));
        String fingerprint = snapshot.heuristics().stream()
            .filter(h -> h.heuristic() == HeuristicResult.Heuristic.FINGERPRINT).findFirst().orElseThrow().value();
        assertTrue(fingerprint.contains("M17"), fingerprint);
        assertTrue(CandidateFactory.createDecodeConfiguration("M17") instanceof DecodeConfigM17);
    }
}
