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

package io.github.dsheirer.module.decode.aprs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.aprs.APRSTestPackets.Channel;
import io.github.dsheirer.module.decode.aprs.message.AX25Message;
import io.github.dsheirer.module.decode.aprs.sync.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * APRS sync detector, framer and decoder tests
 */
public class APRSDecoderTest
{
    private static final String PACKET = APRSTestPackets.HEADER + "=6030.35N/02443.91E_150/002g004t039r001P002p004h00b10125";

    @Test
    void vectorSyncDetectorsMatchScalar()
    {
        APRSSoftSyncDetector scalar = new APRSSoftSyncDetectorScalar();
        List<APRSSoftSyncDetector> vectors = List.of(new APRSSoftSyncDetectorVector64(), new APRSSoftSyncDetectorVector128(),
            new APRSSoftSyncDetectorVector256(), new APRSSoftSyncDetectorVector512());
        Random random = new Random(1);

        for(int x = 0; x < 5000; x++)
        {
            float softBit = random.nextFloat() * 2 - 1;
            float expected = scalar.process(softBit);

            for(APRSSoftSyncDetector vector : vectors)
            {
                assertEquals(expected, vector.process(softBit), 1e-5f, vector.getClass().getSimpleName());
            }
        }
    }

    @Test
    void syncScore()
    {
        APRSSoftSyncDetector detector = new APRSSoftSyncDetectorScalar();
        float score = 0;

        for(char bit : "01111110".toCharArray())
        {
            score = detector.process(bit == '1' ? 1 : -1);
        }

        assertEquals(APRSSoftSyncDetector.MAXIMUM_SCORE, score, 1e-6f);
    }

    /**
     * Frames the symbols
     */
    private static List<AX25Message> framed(String symbols)
    {
        List<AX25Message> messages = new ArrayList<>();
        APRSMessageFramer framer = new APRSMessageFramer();
        framer.setMessageListener(message -> messages.add((AX25Message)message));
        symbols.chars().forEach(symbol -> framer.process(symbol == '1'));
        return messages;
    }

    private static String invert(String symbols, int start, int end)
    {
        StringBuilder sb = new StringBuilder(symbols);

        for(int x = start; x < end; x++)
        {
            sb.setCharAt(x, symbols.charAt(x) == '1' ? '0' : '1');
        }

        return sb.toString();
    }

    @Test
    void framer()
    {
        byte[] frame = APRSTestPackets.frame(PACKET);
        String symbols = APRSTestPackets.symbols(3, frame);
        assertArrayEquals(frame, octets(framed(symbols).getFirst()));
        //Opposite polarity
        assertArrayEquals(frame, octets(framed(invert(symbols, 0, symbols.length())).getFirst()));
        //Consecutive frames that share a flag, with content that needs bit stuffing
        byte[] stuffed = APRSTestPackets.frame(APRSTestPackets.HEADER + "{Q1\u00FF\u00FF~~\u00FE\u007F\u00FC?");
        List<AX25Message> messages = framed(APRSTestPackets.symbols(1, frame, stuffed, frame));
        assertEquals(3, messages.size());
        assertArrayEquals(stuffed, octets(messages.get(1)));
        assertTrue(messages.stream().allMatch(IMessage::isValid));
    }

    @Test
    void framerReferenceFrame()
    {
        byte[] frame = HexFormat.of().parseHex("82a0a4a64040609c60868298986103f0706c61696e207061636b6574fabe");
        List<AX25Message> messages = framed(APRSTestPackets.symbols(2, frame));
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().isValid());
        assertEquals("N0CALL>APRS", messages.getFirst().getHeader());
    }

    /**
     * An error in either flag doesn't lose the frame, and an error in the content is reported.
     */
    @Test
    void framerBitErrors()
    {
        byte[] frame = APRSTestPackets.frame(PACKET);
        String symbols = APRSTestPackets.symbols(1, frame);

        //A symbol error is two adjacent bit errors, and inverting the remaining symbols is a single bit error
        for(int x = 0; x < 8; x++)
        {
            String start = invert(symbols, x, symbols.length());
            assertEquals(1, framed(start).stream().filter(IMessage::isValid).count(), "Start flag error " + x);
            String end = invert(symbols, symbols.length() - 8 + x, symbols.length());
            assertEquals(1, framed(end).stream().filter(IMessage::isValid).count(), "End flag error " + x);
        }

        List<AX25Message> messages = framed(invert(APRSTestPackets.symbols(2, frame), 300, 301));
        assertTrue(messages.stream().noneMatch(IMessage::isValid));
    }

    @Test
    void framerRejectsNoise()
    {
        Random random = new Random(2);
        StringBuilder symbols = new StringBuilder();
        random.ints(500_000, 0, 2).forEach(symbols::append);
        assertEquals(List.of(), framed(symbols.toString()));
    }

    private static byte[] octets(AX25Message message)
    {
        byte[] octets = new byte[message.getMessage().size() / 8];

        for(int x = 0; x < octets.length; x++)
        {
            octets[x] = message.getMessage().getByte(x * 8);
        }

        return octets;
    }

    /**
     * Counts the packets decoded from the audio
     */
    private static int decode(Channel channel, int packets, int flags)
    {
        Random random = new Random(3);
        APRSDecoder decoder = new APRSDecoder();
        int[] count = new int[1];
        decoder.setMessageListener(message -> count[0] += message.isValid() ? 1 : 0);
        decoder.start();
        String symbols = APRSTestPackets.symbols(flags, APRSTestPackets.frame(PACKET));

        for(int x = 0; x < packets; x++)
        {
            float[] audio = APRSTestPackets.audio(symbols, channel, random);

            for(int start = 0; start < audio.length; start += 256)
            {
                decoder.receive(Arrays.copyOfRange(audio, start, Math.min(audio.length, start + 256)));
            }
        }

        return count[0];
    }

    @Test
    void decoder()
    {
        assertEquals(50, decode(Channel.CLEAN, 50, 20), "Clean");
        assertEquals(50, decode(new Channel(0.05, 1, 0, 0), 50, 6), "Short preamble");
        assertTrue(decode(new Channel(0.05, 1, 0, 0), 100, 2) >= 95, "Two flags preamble");
        assertEquals(50, decode(new Channel(0.05, 0.5, 0, 0), 50, 20), "De-emphasized");
        assertEquals(50, decode(new Channel(0.05, 2.0, 0, 0), 50, 20), "Pre-emphasized");
        assertEquals(50, decode(new Channel(0.05, 1, 0.5, 0), 50, 20), "Carrier frequency error");
        assertEquals(50, decode(new Channel(0.05, 1, 0, 0.01), 50, 20), "Fast symbol rate");
        assertEquals(50, decode(new Channel(0.05, 1, 0, -0.01), 50, 20), "Slow symbol rate");
        int noisy = decode(new Channel(0.3, 1, 0, 0), 100, 20);
        assertTrue(noisy >= 90, "Decoded " + noisy + " of 100 noisy packets");
    }

    /**
     * The decoder provides normalized soft symbols and a bitstream that decodes to the same packet.
     */
    @Test
    void feedbackAndBitstream()
    {
        APRSDecoder decoder = new APRSDecoder();
        List<Float> symbols = new ArrayList<>();
        StringBuilder bits = new StringBuilder();
        decoder.setSymbolListener(symbols::add);
        decoder.setBufferListener(buffer -> {
            for(byte value : buffer.array())
            {
                bits.append(String.format("%8s", Integer.toBinaryString(value & 0xFF)).replace(' ', '0'));
            }
        });
        decoder.start();
        decoder.receive(APRSTestPackets.audio(APRSTestPackets.symbols(30, APRSTestPackets.frame(PACKET)), Channel.CLEAN,
            new Random(4)));
        decoder.flushBitstream();
        assertTrue(symbols.stream().allMatch(symbol -> Math.abs(symbol) <= (float)Math.PI));
        double average = symbols.subList(100, 600).stream().mapToDouble(Math::abs).average().orElse(0);
        assertEquals(Math.PI / 2, average, 0.3);
        List<AX25Message> messages = framed(bits.toString()).stream().filter(IMessage::isValid).toList();
        assertEquals(1, messages.size());
        assertFalse(messages.getFirst().toString().isEmpty());
    }
}
