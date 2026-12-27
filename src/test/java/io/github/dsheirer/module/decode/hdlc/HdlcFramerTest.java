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

package io.github.dsheirer.module.decode.hdlc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.BinaryMessage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class HdlcFramerTest
{
    private static final String FLAG = "01111110";
    //Runs of ones within and across octets need stuffed bits
    private static final byte[] CONTENT = {(byte)0xFF, (byte)0xFF, 0x7E, 0x00, (byte)0xF8, 0x1F, 0x12, 0x34};

    @Test
    void calculatesTheStandardCheckValue()
    {
        assertEquals(0x906E, HdlcFCS.calculate("123456789".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void framesShareAFlagAndStuffedBitsAreRemoved()
    {
        String frame = stuff(addFCS(CONTENT));
        List<BinaryMessage> frames = process(new HdlcFramer(9), FLAG + FLAG + frame + FLAG + frame + FLAG);
        assertEquals(2, frames.size());
        assertArrayEquals(CONTENT, frames.getFirst().getBytes());
        assertArrayEquals(CONTENT, frames.getLast().getBytes());
    }

    @Test
    void rejectsErrorsAbortsAndShortFrames()
    {
        byte[] octets = addFCS(CONTENT);
        String frame = stuff(octets);
        assertTrue(process(new HdlcFramer(octets.length + 1), FLAG + frame + FLAG).isEmpty());
        assertEquals(1, process(new HdlcFramer(octets.length), FLAG + frame + FLAG).size());
        assertTrue(process(new HdlcFramer(9), FLAG + frame.substring(0, 30) + "11111111" + frame + FLAG).isEmpty());
        assertTrue(process(new HdlcFramer(9), FLAG + frame + "0" + FLAG).isEmpty());
        octets[3] ^= 1;
        assertTrue(process(new HdlcFramer(9), FLAG + stuff(octets) + FLAG).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new HdlcFramer(2));
    }

    @Test
    void lineDecoderIgnoresPolarity()
    {
        for(int delay = 1; delay <= 2; delay++)
        {
            NRZIDecoder normal = new NRZIDecoder(delay);
            NRZIDecoder inverted = new NRZIDecoder(delay);
            String levels = "0011010001";

            for(int x = 0; x < levels.length(); x++)
            {
                boolean level = levels.charAt(x) == '1';
                boolean bit = normal.decode(level);
                boolean invertedBit = inverted.decode(!level);

                if(x >= delay)
                {
                    assertEquals(levels.charAt(x) == levels.charAt(x - delay), bit);
                    assertEquals(bit, invertedBit);
                }
            }
        }
    }

    private static byte[] addFCS(byte[] content)
    {
        int fcs = HdlcFCS.calculate(content);
        byte[] frame = Arrays.copyOf(content, content.length + 2);
        frame[content.length] = (byte)fcs;
        frame[content.length + 1] = (byte)(fcs >> 8);
        return frame;
    }

    private static String stuff(byte[] octets)
    {
        StringBuilder bits = new StringBuilder();

        for(byte octet : octets)
        {
            for(int x = 0; x < 8; x++)
            {
                bits.append((octet >> x) & 1);
            }
        }

        return bits.toString().replace("11111", "111110");
    }

    private static List<BinaryMessage> process(HdlcFramer framer, String bits)
    {
        List<BinaryMessage> frames = new ArrayList<>();

        for(char bit : bits.toCharArray())
        {
            BinaryMessage frame = framer.process(bit == '1');

            if(frame != null)
            {
                frames.add(frame);
            }
        }

        return frames;
    }
}
