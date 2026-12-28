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

import io.github.dsheirer.module.decode.dstar.coding.DSTARChannelCoding;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Generates D-STAR transmissions as bits and as GMSK baseband samples.
 */
public class DSTARTestSignal
{
    public static final String TEXT = "Hello from sdrtrunk!";
    public static final String GPS = gps();
    public static final int FRAMES = 21 * 5 + 10;

    private DSTARTestSignal()
    {
    }

    private static String gps()
    {
        String content = "GPRMC,120000,A,4146.5200,N,09012.3400,W,0.0,0.0,121226,,";
        return "$" + content + String.format("*%02X", content.chars().reduce(0, (a, b) -> a ^ b));
    }

    /**
     * Header bytes with a valid CRC
     */
    public static byte[] header()
    {
        byte[] header = new byte[DSTARChannelCoding.HEADER_BYTES];
        header[0] = 0x40;
        byte[] callsigns = "N0CALL GN0CALL BCQCQCQ  W1AW    ID52".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(callsigns, 0, header, 3, callsigns.length);
        int crc = DSTARChannelCoding.getCRC(header, 0, 39);
        header[39] = (byte)crc;
        header[40] = (byte)(crc >> 8);
        return header;
    }

    public static byte[] audioFrame(int frame)
    {
        byte[] audio = new byte[9];
        new Random(frame).nextBytes(audio);
        return audio;
    }

    private static void block(ByteArrayOutputStream out, int type, byte[] data, int offset, int length)
    {
        byte[] block = new byte[6];
        Arrays.fill(block, (byte)0x66);
        block[0] = (byte)type;
        System.arraycopy(data, offset, block, 1, length);
        out.writeBytes(block);
    }

    /**
     * Slow data: the text, a GPS line and the header, repeated.
     */
    private static byte[] slowData()
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        while(out.size() < FRAMES * 3)
        {
            byte[] text = TEXT.getBytes(StandardCharsets.US_ASCII);

            for(int part = 0; part < 4; part++)
            {
                block(out, 0x40 + part, text, part * 5, 5);
            }

            for(byte[] data : List.of((GPS + "\r\n").getBytes(StandardCharsets.US_ASCII), header()))
            {
                for(int offset = 0; offset < data.length; offset += 5)
                {
                    int length = Math.min(5, data.length - offset);
                    block(out, (data[0] == '$' ? 0x30 : 0x50) + length, data, offset, length);
                }
            }
        }

        return out.toByteArray();
    }

    private static void add(List<Boolean> bits, long value, int length)
    {
        for(int x = length - 1; x >= 0; x--)
        {
            bits.add(((value >> x) & 1) == 1);
        }
    }

    private static void add(List<Boolean> bits, byte[] bytes)
    {
        for(int x = 0; x < bytes.length * 8; x++)
        {
            bits.add(((bytes[x / 8] >> (x % 8)) & 1) == 1);
        }
    }

    /**
     * Transmission bits: sync, header, voice frames and end pattern.
     */
    public static List<Boolean> transmission()
    {
        List<Boolean> bits = new ArrayList<>();
        add(bits, 0x5555555555555555L, 64);
        add(bits, 0x7650, 15);

        for(boolean bit : DSTARChannelCoding.encodeHeader(header()))
        {
            bits.add(bit);
        }

        byte[] slowData = slowData();
        int pointer = 0;

        for(int frame = 0; frame < FRAMES; frame++)
        {
            add(bits, audioFrame(frame));

            if(frame % 21 == 0)
            {
                add(bits, 0xAAB468, 24);
            }
            else
            {
                add(bits, DSTARChannelCoding.scrambleSlowData(Arrays.copyOfRange(slowData, pointer, pointer + 3)));
                pointer += 3;
            }
        }

        //The final voice frame has the end pattern in place of the slow data
        add(bits, audioFrame(FRAMES));
        add(bits, 0xAAAAAAAA135EL, 48);
        return bits;
    }

    /**
     * Random bits, as demodulated noise.
     */
    public static List<Boolean> noise(int length, long seed)
    {
        Random random = new Random(seed);
        List<Boolean> bits = new ArrayList<>();

        for(int x = 0; x < length; x++)
        {
            bits.add(random.nextBoolean());
        }

        return bits;
    }

    /**
     * GMSK (BT 0.5) samples with noise only before and after the transmission.
     * @param bits to modulate
     * @param sampleRate of the samples
     * @param offset of the carrier in Hertz
     * @param noise standard deviation of i and of q, where the signal amplitude is 1
     * @param inverted to use a negative deviation for a one
     */
    public static float[][] modulate(List<Boolean> bits, double sampleRate, double offset, double noise,
                                     boolean inverted)
    {
        Random random = new Random(42);
        double samplesPerSymbol = sampleRate / 4800.0;
        int lead = (int)(sampleRate / 2);
        int active = (int)(bits.size() * samplesPerSymbol);
        int length = (lead * 2 + active) / 2 * 2;
        double[] frequency = new double[active];

        for(int x = 0; x < active; x++)
        {
            int symbol = (int)(x / samplesPerSymbol);
            frequency[x] = bits.get(Math.min(symbol, bits.size() - 1)) ^ inverted ? 1200.0 : -1200.0;
        }

        double sigma = Math.sqrt(Math.log(2)) / (2 * Math.PI * 0.5) * samplesPerSymbol;
        int span = (int)Math.ceil(sigma * 4);
        double[] taps = new double[span * 2 + 1];
        double sum = 0;

        for(int x = 0; x < taps.length; x++)
        {
            taps[x] = Math.exp(-(x - span) * (x - span) / (2 * sigma * sigma));
            sum += taps[x];
        }

        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0;

        for(int x = 0; x < length; x++)
        {
            int position = x - lead;
            double amplitude = 0;

            if(position >= 0 && position < active)
            {
                double shaped = 0;

                for(int tap = 0; tap < taps.length; tap++)
                {
                    shaped += taps[tap] * frequency[Math.clamp(position + tap - span, 0, active - 1)];
                }

                phase += 2 * Math.PI * (shaped / sum + offset) / sampleRate;
                amplitude = 1;
            }

            i[x] = (float)(amplitude * Math.cos(phase) + noise * random.nextGaussian());
            q[x] = (float)(amplitude * Math.sin(phase) + noise * random.nextGaussian());
        }

        return new float[][]{i, q};
    }
}
