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

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * M17 transmitter for tests, written from the M17 specification and independent of the decoder's channel coding: encodes
 * frames to a bit stream and modulates it to complex baseband.
 */
public class M17TestSignal
{
    public static final int VOICE = 0x0005;
    public static final int VOICE_DATA = 0x0007;
    public static final int PACKET = 0x0000;
    private static final String ALPHABET = " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-/.";
    private static final int[] RANDOMIZER = {
        0xD6, 0xB5, 0xE2, 0x30, 0x82, 0xFF, 0x84, 0x62, 0xBA, 0x4E, 0x96, 0x90, 0xD8, 0x98, 0xDD, 0x5D,
        0x0C, 0xC8, 0x52, 0x43, 0x91, 0x1D, 0xF8, 0x6E, 0x68, 0x2F, 0x35, 0xDA, 0x14, 0xEA, 0xCD, 0x76,
        0x19, 0x8D, 0xD5, 0x80, 0xD1, 0x33, 0x87, 0x13, 0x57, 0x18, 0x2D, 0x29, 0x78, 0xC3};
    //Golay parity of each data bit, from the least significant
    private static final int[] GOLAY = {0x8EB, 0x93E, 0xA97, 0xDC6, 0x367, 0x6CD, 0xD99, 0x3DA, 0x7B4, 0xF68, 0x63B,
        0xC75};
    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};
    private static final double[] SYMBOLS = {1.0 / 3.0, 1.0, -1.0 / 3.0, -1.0};

    private final StringBuilder mBits = new StringBuilder();

    public static int crc(byte[] data)
    {
        int crc = 0xFFFF;

        for(byte b: data)
        {
            for(int bit = 7; bit >= 0; bit--)
            {
                boolean feedback = ((crc >> 15) & 1) != ((b >> bit) & 1);
                crc = (crc << 1) & 0xFFFF;

                if(feedback)
                {
                    crc ^= 0x5935;
                }
            }
        }

        return crc;
    }

    public static long address(String callsign)
    {
        if(callsign.equals("@ALL"))
        {
            return 0xFFFFFFFFFFFFL;
        }

        long value = 0;

        for(int x = callsign.length() - 1; x >= 0; x--)
        {
            value = value * 40 + ALPHABET.indexOf(callsign.charAt(x));
        }

        return value;
    }

    public static int golay(int data)
    {
        int parity = 0;

        for(int x = 0; x < 12; x++)
        {
            if((data & (1 << x)) != 0)
            {
                parity ^= GOLAY[x];
            }
        }

        return (data << 12) | parity;
    }

    public static byte[] withCRC(byte[] data)
    {
        int crc = crc(data);
        byte[] result = java.util.Arrays.copyOf(data, data.length + 2);
        result[data.length] = (byte)(crc >> 8);
        result[data.length + 1] = (byte)crc;
        return result;
    }

    /**
     * Link setup of 30 bytes including the CRC
     */
    public static byte[] linkSetup(String to, String from, int type, byte[] meta)
    {
        byte[] data = new byte[28];

        for(int x = 0; x < 6; x++)
        {
            data[x] = (byte)(address(to) >> (40 - 8 * x));
            data[6 + x] = (byte)(address(from) >> (40 - 8 * x));
        }

        data[12] = (byte)(type >> 8);
        data[13] = (byte)type;
        System.arraycopy(meta, 0, data, 14, Math.min(14, meta.length));
        return withCRC(data);
    }

    /**
     * Metadata block of a text message
     * @param block index
     * @param blocks in the text
     */
    public static byte[] textBlock(String text, int block, int blocks)
    {
        byte[] meta = new byte[14];
        java.util.Arrays.fill(meta, (byte)' ');
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        meta[0] = (byte)((((1 << blocks) - 1) << 4) | (1 << block));

        for(int x = 0; x < 13 && block * 13 + x < bytes.length; x++)
        {
            meta[x + 1] = bytes[block * 13 + x];
        }

        return meta;
    }

    private static String bits(long value, int length)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = length - 1; x >= 0; x--)
        {
            sb.append((value >> x) & 1);
        }

        return sb.toString();
    }

    public static String bits(byte[] data)
    {
        StringBuilder sb = new StringBuilder();

        for(byte b: data)
        {
            sb.append(bits(b & 0xFF, 8));
        }

        return sb.toString();
    }

    /**
     * Convolutional encoder with puncturing
     */
    private static String encode(String data, String puncture)
    {
        StringBuilder sb = new StringBuilder();
        int register = 0;
        int index = 0;

        for(char c: (data + "0000").toCharArray())
        {
            register = ((register << 1) | (c - '0')) & 0x1F;
            int[] outputs = {Integer.bitCount(register & 0b11001) & 1, Integer.bitCount(register & 0b10111) & 1};

            for(int output: outputs)
            {
                if(puncture.charAt(index++ % puncture.length()) == '1')
                {
                    sb.append(output);
                }
            }
        }

        return sb.toString();
    }

    /**
     * Appends a frame: sync, and the interleaved and randomized payload
     */
    private void frame(int sync, String coded)
    {
        if(coded.length() < 368)
        {
            throw new IllegalArgumentException("Coded length " + coded.length());
        }

        mBits.append(bits(sync, 16));

        for(int x = 0; x < 368; x++)
        {
            int bit = coded.charAt((45 * x + 92 * x * x) % 368) - '0';
            mBits.append(bit ^ ((RANDOMIZER[x / 8] >> (7 - x % 8)) & 1));
        }
    }

    public M17TestSignal preamble()
    {
        mBits.append("0111".repeat(96));
        return this;
    }

    public M17TestSignal linkSetupFrame(byte[] linkSetup)
    {
        frame(0x55F7, encode(bits(linkSetup), "1" + "1011".repeat(15)));
        return this;
    }

    public M17TestSignal streamFrame(byte[] linkSetup, int lichCounter, int frameNumber, boolean end, byte[] payload)
    {
        String lich = bits(linkSetup).substring(lichCounter * 40, lichCounter * 40 + 40) + bits(lichCounter << 5, 8);
        StringBuilder coded = new StringBuilder();

        for(int x = 0; x < 48; x += 12)
        {
            coded.append(bits(golay(Integer.parseInt(lich.substring(x, x + 12), 2)), 24));
        }

        coded.append(encode(bits(frameNumber | (end ? 0x8000 : 0), 16) + bits(payload), "111111111110"));
        frame(0xFF5D, coded.toString());
        return this;
    }

    public M17TestSignal packetFrame(byte[] data, boolean end, int counter)
    {
        frame(0x75FF, encode(bits(java.util.Arrays.copyOf(data, 25)) + (end ? "1" : "0") + bits(counter, 5),
            "11111110"));
        return this;
    }

    public M17TestSignal bertFrames(int count)
    {
        int register = 1;

        for(int f = 0; f < count; f++)
        {
            StringBuilder data = new StringBuilder();

            for(int x = 0; x < 197; x++)
            {
                int bit = ((register >> 8) ^ (register >> 4)) & 1;
                register = ((register << 1) | bit) & 0x1FF;
                data.append(bit);
            }

            frame(0xDF55, encode(data.toString(), "111111111110"));
        }

        return this;
    }

    public M17TestSignal endOfTransmission()
    {
        mBits.append(bits(0x555D, 16).repeat(24));
        return this;
    }

    /**
     * Voice transmission with random payload from the preamble to the end of transmission
     */
    public static M17TestSignal voice(byte[] linkSetup, int frames, long seed)
    {
        Random random = new Random(seed);
        M17TestSignal signal = new M17TestSignal().preamble().linkSetupFrame(linkSetup);

        for(int x = 0; x < frames; x++)
        {
            byte[] payload = new byte[16];
            random.nextBytes(payload);
            signal.streamFrame(linkSetup, x % 6, x, x == frames - 1, payload);
        }

        return signal.endOfTransmission();
    }

    /**
     * Packet transmission from the preamble to the end of transmission
     * @param packet without the CRC
     */
    public static M17TestSignal packet(byte[] linkSetup, byte[] packet)
    {
        M17TestSignal signal = new M17TestSignal().preamble().linkSetupFrame(linkSetup);
        byte[] data = withCRC(packet);

        for(int x = 0; x < data.length; x += 25)
        {
            byte[] chunk = java.util.Arrays.copyOfRange(data, x, Math.min(x + 25, data.length));
            boolean end = x + 25 >= data.length;
            signal.packetFrame(chunk, end, end ? chunk.length : x / 25);
        }

        return signal.endOfTransmission();
    }

    public static byte[] sms(String text)
    {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(5);
        packet.writeBytes(text.getBytes(StandardCharsets.UTF_8));
        packet.write(0);
        return packet.toByteArray();
    }

    public String getBits()
    {
        return mBits.toString();
    }

    /**
     * Drops bits from the start, for a late entry
     */
    public M17TestSignal skipBits(int count)
    {
        mBits.delete(0, count);
        return this;
    }

    public M17TestSignal invertBits(int start, int count)
    {
        for(int x = start; x < start + count; x++)
        {
            mBits.setCharAt(x, mBits.charAt(x) == '1' ? '0' : '1');
        }

        return this;
    }

    public Dibit[] getDibits()
    {
        Dibit[] dibits = new Dibit[mBits.length() / 2];

        for(int x = 0; x < dibits.length; x++)
        {
            dibits[x] = DIBITS[(mBits.charAt(x * 2) - '0') * 2 + mBits.charAt(x * 2 + 1) - '0'];
        }

        return dibits;
    }

    /**
     * Root raised cosine impulse response, alpha 0.5, at a time in symbols
     */
    private static double pulse(double t)
    {
        double a = 0.5;

        if(Math.abs(t) < 1e-9)
        {
            return 1 - a + 4 * a / Math.PI;
        }
        else if(Math.abs(Math.abs(t) - 1 / (4 * a)) < 1e-9)
        {
            return a / Math.sqrt(2) * ((1 + 2 / Math.PI) * Math.sin(Math.PI / (4 * a)) +
                (1 - 2 / Math.PI) * Math.cos(Math.PI / (4 * a)));
        }

        return (Math.sin(Math.PI * t * (1 - a)) + 4 * a * t * Math.cos(Math.PI * t * (1 + a))) /
            (Math.PI * t * (1 - 16 * a * a * t * t));
    }

    /**
     * Modulates the signal, with half a second of noise before and after it
     * @param sampleRate in Hertz
     * @param carrierOffset in Hertz
     * @param deviation of the outer symbols in Hertz
     * @param snrDb in the 4800 Hz symbol rate bandwidth
     * @param seed of the noise and the symbol phase
     * @return I and Q
     */
    public float[][] modulate(double sampleRate, double carrierOffset, double deviation, double snrDb, long seed)
    {
        Random random = new Random(seed);
        int padding = (int)(sampleRate / 2);
        double samplesPerSymbol = sampleRate / 4800.0;
        double start = padding + random.nextDouble() * samplesPerSymbol;
        int symbols = mBits.length() / 2;
        int length = (int)(symbols * samplesPerSymbol);
        double[] levels = new double[symbols];

        for(int x = 0; x < symbols; x++)
        {
            levels[x] = SYMBOLS[(mBits.charAt(x * 2) - '0') * 2 + mBits.charAt(x * 2 + 1) - '0'];
        }

        float[][] iq = new float[2][length + 2 * padding];
        double sigma = Math.sqrt(Math.pow(10.0, -snrDb / 10.0) * sampleRate / 4800.0 / 2.0);
        double phase = random.nextDouble() * 6;

        for(int x = 0; x < iq[0].length; x++)
        {
            double time = (x - start) / samplesPerSymbol;
            double frequency = 0;

            for(int symbol = Math.max(0, (int)time - 8); symbol < Math.min(symbols, (int)time + 9); symbol++)
            {
                frequency += levels[symbol] * pulse(time - symbol);
            }

            phase += 2.0 * Math.PI * (frequency * deviation + carrierOffset) / sampleRate;
            boolean on = time >= 0 && time < symbols;
            iq[0][x] = (float)((on ? Math.cos(phase) : 0) + sigma * random.nextGaussian());
            iq[1][x] = (float)((on ? Math.sin(phase) : 0) + sigma * random.nextGaussian());
        }

        return iq;
    }

    /**
     * Sends samples to a listener in buffers
     */
    public static void send(float[][] iq, double sampleRate, io.github.dsheirer.sample.Listener<ComplexSamples> listener)
    {
        for(int x = 0; x < iq[0].length; x += 1024)
        {
            int end = Math.min(x + 1024, iq[0].length);
            listener.receive(new ComplexSamples(java.util.Arrays.copyOfRange(iq[0], x, end),
                java.util.Arrays.copyOfRange(iq[1], x, end), 1_000_000L + (long)(x * 1000.0 / sampleRate)));
        }
    }
}
