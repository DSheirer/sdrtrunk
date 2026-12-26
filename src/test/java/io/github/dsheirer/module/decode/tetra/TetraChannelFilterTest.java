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
package io.github.dsheirer.module.decode.tetra;

import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertEquivalentAtFilterRate;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertEquivalentAtRate;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertFlagIgnoredWhenDecimating;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertUndecimatedRatesMatchDecoder;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertUnflaggedEventRestoresFilter;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.bytes;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.getInterfererOffset;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.impair;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.of;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.run;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport.DecoderUnderTest;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.phy.TetraSymbolProcessor;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * TETRA decoder channel filter, its root raised cosine matched filter, on a synthetic trunked downlink: at the
 * filter's sample rate, with and without a carrier offset, and at 1.024 times it, the decoded messages, the soft
 * symbols, the symbol stream and the decoder's source events are identical whether the decoder filters the raw
 * channel itself or receives it pre-filtered with the published taps and the channel filter flag, the flag changes
 * nothing at a sample rate where the decoder decimates, and the published taps are the decoder's own design.
 */
public class TetraChannelFilterTest
{
    private static final int FRAMES = 50;
    private static final int SWEEP_FRAMES = 18;
    private static final double NOISE = 0.05;
    private static final double CARRIER_OFFSET = 1000.0;

    private static float[][] signal(double sampleRate, int frames)
    {
        return TetraDecoderTest.trunkedSignal(frames).modulate(sampleRate);
    }

    /**
     * Shifts the signal by a carrier offset, in place.
     */
    private static float[][] shift(float[][] signal, double sampleRate, double carrierOffset)
    {
        for(int n = 0; n < signal[0].length; n++)
        {
            double angle = 2.0 * Math.PI * carrierOffset * n / sampleRate;
            float cos = (float)Math.cos(angle);
            float sin = (float)Math.sin(angle);
            float i = signal[0][n];
            float q = signal[1][n];
            signal[0][n] = i * cos - q * sin;
            signal[1][n] = q * cos + i * sin;
        }

        return signal;
    }

    private static long validSync(List<String> output)
    {
        return output.stream().filter(item -> item.startsWith("S")).count();
    }

    private static DecoderUnderTest decoder(List<String> output)
    {
        TetraDecoder decoder = new TetraDecoder(new DecodeConfigTetra());
        decoder.setMessageListener(message -> output.add(message(message)));
        decoder.setBufferListener(buffer -> output.add(bytes(buffer)));
        decoder.setSymbolListener(symbol -> output.add("Y" + Integer.toHexString(Float.floatToRawIntBits(symbol))));
        decoder.setSourceEventListener(event -> output.add("E" + event.getEvent() + " " + event.getValue()));
        decoder.start();
        return of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
    }

    private static String message(IMessage message)
    {
        return (message instanceof MacSync && message.isValid() ? "S" : "M") + message;
    }

    @Test
    void matchedFilter()
    {
        ChannelSpecification.ChannelFilter filter = TetraDecoder.getChannelFilter();
        double rate = filter.sampleRate();
        float[][] raw = impair(signal(rate, FRAMES), rate, getInterfererOffset(filter, rate), 1.0, NOISE, 1);
        assertEquivalentAtFilterRate("TETRA", TetraChannelFilterTest::decoder, raw, filter);
        assertUnflaggedEventRestoresFilter("TETRA", TetraChannelFilterTest::decoder, raw, filter);

        //The comparison covers decoded messages: nearly every synchronization burst decodes
        long valid = validSync(run(TetraChannelFilterTest::decoder, raw, rate, false, null));
        assertTrue(valid >= FRAMES - 5, "TETRA valid SYNC: " + valid);

        double otherRate = rate * 1.024;
        float[][] other = impair(signal(otherRate, FRAMES), otherRate, getInterfererOffset(filter, otherRate), 1.0,
            NOISE, 4);
        assertEquivalentAtRate("TETRA", TetraChannelFilterTest::decoder, other, filter, otherRate);
        valid = validSync(run(TetraChannelFilterTest::decoder, other, otherRate, true, filter.getTaps(otherRate)));
        assertTrue(valid >= FRAMES - 5, "TETRA valid SYNC at " + otherRate + " Hz: " + valid);

        //The matched filter comes ahead of the carrier offset recovery, so a carrier offset changes nothing
        float[][] offset = impair(shift(signal(rate, FRAMES), rate, CARRIER_OFFSET), rate,
            getInterfererOffset(filter, rate), 1.0, NOISE, 5);
        assertEquivalentAtFilterRate("TETRA with a carrier offset", TetraChannelFilterTest::decoder, offset, filter);
        valid = validSync(run(TetraChannelFilterTest::decoder, offset, rate, true, filter.getTaps(rate)));
        assertTrue(valid >= FRAMES - 5, "TETRA valid SYNC with a carrier offset: " + valid);

        double decimatingRate = rate * 2.0;
        assertFlagIgnoredWhenDecimating("TETRA", TetraChannelFilterTest::decoder, impair(signal(decimatingRate,
            FRAMES), decimatingRate, getInterfererOffset(filter, rate), 1.0, NOISE, 2), decimatingRate);
    }

    /**
     * The filter's undecimated rates are exactly the rates where the decoder skips its matched filter when flagged.
     */
    @Test
    void undecimatedRatesMatchTheDecoder()
    {
        assertUndecimatedRatesMatchDecoder("TETRA", TetraChannelFilterTest::decoder, TetraDecoder.getChannelFilter(),
            rate -> signal(rate, SWEEP_FRAMES));
    }

    /**
     * The published taps are the decoder's own root raised cosine design at the filter's sample rate and at other
     * rates, the pass and stop frequencies are the edges of its roll-off, and the configuration publishes the filter.
     */
    @Test
    void tapsAreTheDecodersOwnDesign()
    {
        ChannelSpecification.ChannelFilter filter = TetraDecoder.getChannelFilter();

        for(double rate : new double[]{50000.0, 51200.0, 36000.0, 64000.0})
        {
            assertArrayEquals(FilterFactory.getRootRaisedCosineFilter(rate, TetraSymbolProcessor.SYMBOL_RATE, 0.35,
                12), filter.getTaps(rate), "TETRA at " + rate);
        }

        assertEquals(50000.0, filter.sampleRate());
        assertEquals(0.65 * 9000.0, filter.passFrequency(), 1e-9);
        assertEquals(1.35 * 9000.0, filter.stopFrequency(), 1e-9);

        ChannelSpecification specification = new DecodeConfigTetra().getChannelSpecification();
        assertTrue(specification.hasChannelFilter());
        ChannelSpecification.ChannelFilter published = specification.getChannelFilter();
        assertEquals(filter.sampleRate(), published.sampleRate());
        assertEquals(filter.passFrequency(), published.passFrequency());
        assertEquals(filter.stopFrequency(), published.stopFrequency());
        assertArrayEquals(filter.getTaps(filter.sampleRate()), published.getTaps(filter.sampleRate()));
    }

    /**
     * A sample rate that the decoder can't use leaves it unconfigured, exactly as without the channel filter hook: the
     * rate change throws, and receive() then ignores the samples, with or without the flag.
     */
    @Test
    void unsupportedSampleRateLeavesTheDecoderUnconfigured()
    {
        for(boolean flag : new boolean[]{false, true})
        {
            List<String> output = new ArrayList<>();
            DecoderUnderTest decoder = decoder(output);
            SourceEvent event = SourceEvent.sampleRateChange(30000.0, flag, "Test");
            assertThrows(IllegalArgumentException.class, () -> decoder.getSourceEventListener().receive(event));
            float[][] signal = signal(30000.0, 2);
            ComplexSamples samples = new ComplexSamples(Arrays.copyOf(signal[0], 2048), Arrays.copyOf(signal[1], 2048),
                0);
            assertDoesNotThrow(() -> decoder.receive(samples));
            decoder.stop();
            assertTrue(output.isEmpty(), "output " + output.size());
        }
    }

    /**
     * A rejected rate change after a flagged one leaves the decoder with its configured matched filter, which it then
     * applies, exactly as after an unflagged one.
     */
    @Test
    void rejectedRateChangeAfterFlaggedOneStillFilters()
    {
        ChannelSpecification.ChannelFilter filter = TetraDecoder.getChannelFilter();
        double rate = filter.sampleRate();
        float[][] raw = impair(signal(rate, SWEEP_FRAMES), rate, getInterfererOffset(filter, rate), 1.0, NOISE, 6);
        List<String> expected = run(TetraChannelFilterTest::decoder, raw, rate, false, null);
        assertFalse(expected.isEmpty());

        List<String> output = new ArrayList<>();
        DecoderUnderTest decoder = decoder(output);
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(rate, true, "Test"));
        assertThrows(IllegalArgumentException.class, () -> decoder.getSourceEventListener()
            .receive(SourceEvent.sampleRateChange(30000.0, false, "Test")));

        for(int offset = 0; offset + ChannelFilterTestSupport.BUFFER_SIZE <= raw[0].length;
            offset += ChannelFilterTestSupport.BUFFER_SIZE)
        {
            decoder.receive(new ComplexSamples(Arrays.copyOfRange(raw[0], offset, offset +
                ChannelFilterTestSupport.BUFFER_SIZE), Arrays.copyOfRange(raw[1], offset, offset +
                ChannelFilterTestSupport.BUFFER_SIZE), (long)(offset * 1000.0 / rate)));
        }

        decoder.stop();
        ChannelFilterTestSupport.assertSame("TETRA after a rejected rate change", expected, output);
    }
}
