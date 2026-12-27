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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.module.decode.aprs.message.APRSMessageFactory;
import io.github.dsheirer.module.decode.aprs.message.AX25Message;
import io.github.dsheirer.module.decode.hdlc.HdlcFCS;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * Creates APRS frames, tone symbols and AFSK audio from packets in the monitor format: SOURCE>DESTINATION,PATH*:content
 */
public class APRSTestPackets
{
    public static final String HEADER = "N0CALL-9>APRS,WIDE1-1*,WIDE2-1:";
    private static final double SAMPLE_RATE = 8000.0;

    /**
     * Octets of the frame, including the FCS
     */
    public static byte[] frame(String packet)
    {
        int split = packet.indexOf(':');
        String[] stations = packet.substring(0, split).split("[>,]");
        ByteArrayOutputStream octets = new ByteArrayOutputStream();

        for(int x = 0; x < stations.length; x++)
        {
            //Destination is first
            String station = x < 2 ? stations[1 - x] : stations[x];
            boolean repeated = station.endsWith("*");
            String[] parts = station.replace("*", "").split("-");

            for(int y = 0; y < 6; y++)
            {
                octets.write((y < parts[0].length() ? parts[0].charAt(y) : ' ') << 1);
            }

            octets.write((repeated ? 0x80 : 0) | 0x60 | (parts.length > 1 ? Integer.parseInt(parts[1]) << 1 : 0) |
                (x == stations.length - 1 ? 1 : 0));
        }

        octets.write(0x03);
        octets.write(0xF0);
        octets.writeBytes(packet.substring(split + 1).getBytes(StandardCharsets.ISO_8859_1));
        return addFCS(octets.toByteArray());
    }

    /**
     * Appends the FCS
     */
    public static byte[] addFCS(byte[] content)
    {
        int fcs = HdlcFCS.calculate(content);
        byte[] frame = java.util.Arrays.copyOf(content, content.length + 2);
        frame[content.length] = (byte)fcs;
        frame[content.length + 1] = (byte)(fcs >> 8);
        return frame;
    }

    /**
     * Creates the message class for a frame
     */
    public static AX25Message message(byte[] frame, boolean valid)
    {
        BinaryMessage message = new BinaryMessage(frame.length * 8);

        for(int x = 0; x < frame.length; x++)
        {
            message.setByte(x * 8, frame[x]);
        }

        return APRSMessageFactory.create(message, valid, 1000);
    }

    /**
     * Creates the message class for a packet
     */
    public static AX25Message message(String packet)
    {
        return message(frame(packet), true);
    }

    /**
     * Creates the message class for content from the default station
     */
    public static AX25Message content(String content)
    {
        return message(HEADER + content);
    }

    /**
     * Tone symbols (1 = mark) for a transmission of frames that are separated by a single flag.
     * @param flags in the preamble
     */
    public static String symbols(int flags, byte[]... frames)
    {
        StringBuilder bits = new StringBuilder("01111110".repeat(flags));

        for(byte[] frame : frames)
        {
            int ones = 0;

            for(byte octet : frame)
            {
                for(int x = 0; x < 8; x++)
                {
                    boolean bit = ((octet >> x) & 1) == 1;
                    bits.append(bit ? '1' : '0');
                    ones = bit ? ones + 1 : 0;

                    if(ones == 5)
                    {
                        bits.append('0');
                        ones = 0;
                    }
                }
            }

            bits.append("01111110");
        }

        StringBuilder symbols = new StringBuilder();
        boolean mark = true;

        for(int x = 0; x < bits.length(); x++)
        {
            mark = (bits.charAt(x) == '1') == mark;
            symbols.append(mark ? '1' : '0');
        }

        return symbols.toString();
    }

    /**
     * Audio channel impairments
     * @param noise standard deviation, where the mark tone amplitude is 1.0
     * @param twist amplitude of the space tone relative to the mark tone
     * @param offset DC offset
     * @param rate symbol rate error, as a ratio
     */
    public record Channel(double noise, double twist, double offset, double rate)
    {
        public static final Channel CLEAN = new Channel(0, 1, 0, 0);
    }

    /**
     * AFSK modulates the symbols to 8 kHz audio, with silence (noise) before and after.
     */
    public static float[] audio(String symbols, Channel channel, Random random)
    {
        double samplesPerSymbol = SAMPLE_RATE / (1200.0 * (1 + channel.rate()));
        int lead = 200 + random.nextInt(50);
        double start = lead + random.nextDouble();
        float[] audio = new float[lead + (int)(symbols.length() * samplesPerSymbol) + 200];
        double phase = random.nextDouble() * 2 * Math.PI;

        for(int x = 0; x < audio.length; x++)
        {
            int symbol = (int)Math.floor((x - start) / samplesPerSymbol);
            double value = channel.offset();

            if(x >= start && symbol < symbols.length())
            {
                boolean mark = symbols.charAt(symbol) == '1';
                phase += 2 * Math.PI * (mark ? 1200.0 : 2200.0) / SAMPLE_RATE;
                value += Math.sin(phase) * (mark ? 1.0 : channel.twist());
            }

            audio[x] = (float)(0.3 * (value + random.nextGaussian() * channel.noise()));
        }

        return audio;
    }
}
