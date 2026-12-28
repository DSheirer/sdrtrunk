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

package io.github.dsheirer.module.decode.dgps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.DgpsCandidate;
import io.github.dsheirer.module.decode.dgps.message.DgpsMessage;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DgpsDecoderTest
{
    //Fixed vectors include precalculated FCS values, independent of the decoder's CRC implementation.
    //Four consecutive pages across the four-bit sequence rollover (13, 14, 15, 0).
    private static final String[] PAGES = {
        "888ea0a6404060a48a8c404040e1133d0200940a0d000e01060610bcff0293037177",
        "888ea0a6404060a48a8c404040e1133e0200940a0d010e150d6e771d408caa034ddb",
        "888ea0a6404060a48a8c404040e1133f0200940a0d020ebcb3c0c34000412e03c692",
        "888ea0a6404060a48a8c404040e113300200940a0d030e88c58a8000e203f8038441"};

    @Test
    void assemblesStationPosition()
    {
        for(int rate: new int[]{25000, 50000})
        {
            List<DgpsMessage> messages = decode(rate, PAGES);
            assertEquals(4, messages.size());
            assertEquals(13, messages.getFirst().station());
            assertEquals(1000, messages.getFirst().getTimestamp());
            assertNull(messages.get(2).getLocation());
            assertEquals("43.872469, -78.713043", messages.getLast().getLocationText());
        }

        List<DgpsMessage> partial = decode(50000, PAGES[0], PAGES[2], PAGES[3]);
        assertEquals(3, partial.size());
        assertTrue(partial.stream().allMatch(message -> message.getLocation() == null));
    }

    @Test
    void validatesBothChecksumsAndTheAddresses()
    {
        //Bad FCS, bad CMR sum with good FCS, and wrong destination with both checksums valid.
        for(String frame: List.of("888ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff02930316af",
            "888ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff020003239d",
            "828ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff029303f1e3"))
        {
            assertTrue(decode(50000, frame).isEmpty());
        }
    }

    @Test
    void analyzerCandidateReportsTheStation()
    {
        DgpsCandidate candidate = new DgpsCandidate();
        candidate.start(50000);
        signal(50000, PAGES).forEach(candidate::receive);
        assertTrue(candidate.isRunning());
        CandidateResult result = candidate.getResult();
        assertEquals("DGPS", result.name());
        assertEquals(4, result.validMessages());
        assertTrue(result.score() >= 0.8);
        assertEquals("13", result.detailValues().get("Reference Station"));
        assertEquals("43.872469, -78.713043", result.detailValues().get("Source Location"));

        DgpsCandidate unsupported = new DgpsCandidate();
        unsupported.start(12500);
        assertFalse(unsupported.isRunning());
    }

    @Test
    void providesOneScaledSymbolForEachSymbolPeriod()
    {
        for(int rate: new int[]{25000, 50000})
        {
            List<Float> symbols = new ArrayList<>();
            DgpsDecoder decoder = new DgpsDecoder();
            decoder.setSymbolListener(symbols::add);
            decoder.setSampleRate(rate);
            decoder.start();
            List<ComplexSamples> signal = signal(rate, PAGES);
            signal.forEach(decoder.getComplexSamplesListener()::receive);

            int samples = signal.stream().mapToInt(buffer -> buffer.i().length).sum();
            assertEquals(samples * 9600.0 / rate, symbols.size(), 2.0);
            //After the eye opens, the symbols are on two separate levels at +/- PI/2
            List<Float> settled = symbols.subList(100, symbols.size());
            assertTrue(settled.stream().allMatch(symbol -> Math.abs(symbol) <= (float)Math.PI));

            //The peaking at 25 kHz overshoots on this signal, which doesn't have a transmit filter
            if(rate == 50000)
            {
                assertEquals(Math.PI / 2, settled.stream().mapToDouble(Math::abs).average().orElseThrow(), 0.25);
            }

            long open = settled.stream().filter(symbol -> Math.abs(symbol) > Math.PI / 4).count();
            assertTrue(open > settled.size() * 0.98, rate + " Hz: " + open + " of " + settled.size());
            assertTrue(settled.stream().anyMatch(symbol -> symbol > 0));
            assertTrue(settled.stream().anyMatch(symbol -> symbol < 0));
        }
    }

    private static List<DgpsMessage> decode(int rate, String... frames)
    {
        List<IMessage> messages = new ArrayList<>();
        DgpsDecoder decoder = new DgpsDecoder();
        decoder.setMessageListener(messages::add);
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(rate));
        decoder.start();
        signal(rate, frames).forEach(decoder.getComplexSamplesListener()::receive);
        return messages.stream().map(message -> assertInstanceOf(DgpsMessage.class, message)).toList();
    }

    /**
     * Symbol levels for a frame, with a line code that compares levels two symbols apart
     */
    private static String levels(String hex)
    {
        StringBuilder bits = new StringBuilder();
        for(byte value: HexFormat.of().parseHex(hex))
        {
            for(int x = 0; x < 8; x++)
            {
                bits.append((value >> x) & 1);
            }
        }

        String data = "01111110".repeat(4) + bits.toString().replace("11111", "111110") + "01111110";
        StringBuilder levels = new StringBuilder("00");
        for(char bit: data.toCharArray())
        {
            int previous = levels.charAt(levels.length() - 2) - '0';
            levels.append(bit == '0' ? 1 - previous : previous);
        }
        return levels.toString();
    }

    /**
     * 2FSK with fractional symbol timing, a carrier offset, noise and deliberately misaligned buffer boundaries.
     */
    private static List<ComplexSamples> signal(int rate, String... frames)
    {
        StringBuilder data = new StringBuilder("01".repeat(24));
        for(String frame: frames)
        {
            data.append(levels(frame));
        }
        data.append("01010101");

        float[] i = new float[(int)(data.length() * rate / 9600.0)];
        float[] q = new float[i.length];
        Random noise = new Random(17);
        double carrier = 0;

        for(int x = 0; x < i.length; x++)
        {
            boolean mark = data.charAt((int)((x + 0.37) * 9600 / rate)) == '1';
            carrier += 2 * Math.PI * (615 + (mark ? 3000 : -3000)) / rate;
            i[x] = (float)(0.6 * Math.cos(carrier) + 0.003 * noise.nextGaussian());
            q[x] = (float)(0.6 * Math.sin(carrier) + 0.003 * noise.nextGaussian());
        }

        List<ComplexSamples> buffers = new ArrayList<>();
        for(int start = 0; start < i.length; start += 137)
        {
            int end = Math.min(start + 137, i.length);
            buffers.add(new ComplexSamples(Arrays.copyOfRange(i, start, end), Arrays.copyOfRange(q, start, end), 1000));
        }
        return buffers;
    }
}
