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
package io.github.dsheirer.dsp.filter.channelizer.ols;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.RealNativeBuffer;
import io.github.dsheirer.buffer.RealNativeBufferAssembler;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real sample buffers through OverlapSaveChannelManager.receive(): read directly by a real input channelizer, and
 * converted to complex samples for a complex input channelizer.
 */
public class OverlapSaveChannelManagerRealTest
{
    private static final double RATE = 2_500_000;
    private static final float SCALE = 1.0f / 32768.0f;
    private static final int BUFFER = 131072;
    private static final double OFFSET = 412_500;
    private static final double TONE = 1234.5;

    /**
     * Buffers of a real tone at complex offset OFFSET + TONE, as the tuner controllers build them.
     */
    private static List<RealNativeBuffer> buffers(int count)
    {
        double f = 0.25 - (OFFSET + TONE) / (2.0 * RATE);
        RealNativeBufferAssembler assembler = new RealNativeBufferAssembler(SCALE);
        List<RealNativeBuffer> buffers = new ArrayList<>();
        long n = 0;

        for(int b = 0; b < count; b++)
        {
            short[] samples = new short[BUFFER];

            for(int x = 0; x < BUFFER; x++, n++)
            {
                samples[x] = (short)Math.round(30000 * Math.cos(2.0 * Math.PI * f * n));
            }

            buffers.add(assembler.next(samples, false, (long)(b * BUFFER / 2 / RATE * 1000), (float)(RATE / 1000)));
        }

        return buffers;
    }

    private static SignalTools.Collector channel(OverlapSaveChannelizer channelizer)
    {
        SignalTools.Collector collector = new SignalTools.Collector();
        List<Listener<ComplexSamples>> listeners = new ArrayList<>();
        listeners.add(collector);
        new ChannelizerPaths.OverlapSave(channelizer, 0, new long[]{Math.round(OFFSET)},
            ChannelizerPaths.Output.DECODER_INPUT, DecoderSpec.P25_LSM, listeners);
        return collector;
    }

    private static double amplitude(OverlapSaveChannelizer channelizer, SignalTools.Collector collector)
    {
        double rate = channelizer.getBinWidth() * Math.round(DecoderSpec.DECODER_INPUT_RATE / channelizer.getBinWidth());
        double[][] samples = collector.get();
        int skip = samples[0].length / 4;
        double[][] tail = {Arrays.copyOfRange(samples[0], skip, samples[0].length),
            Arrays.copyOfRange(samples[1], skip, samples[1].length)};
        double[][] fit = SignalTools.fit(tail, skip, rate, new double[]{TONE});
        return Math.hypot(fit[0][0], fit[0][1]);
    }

    @Test
    public void realBuffersReachBothChannelizerTypes()
    {
        List<RealNativeBuffer> buffers = buffers(20);
        OverlapSaveChannelizer real = OverlapSaveChannelizer.createRealInput(RATE);
        OverlapSaveChannelizer complex = OverlapSaveChannelizer.create(RATE);
        SignalTools.Collector realChannel = channel(real);
        SignalTools.Collector complexChannel = channel(complex);

        for(RealNativeBuffer buffer : buffers)
        {
            OverlapSaveChannelManager.receive(real, buffer);
            OverlapSaveChannelManager.receive(complex, buffer);
        }

        double expected = 30000 * SCALE;
        double realError = 20 * Math.log10(amplitude(real, realChannel) / expected);
        double complexError = 20 * Math.log10(amplitude(complex, complexChannel) / expected);
        System.out.printf("tone amplitude error: real input %+.4f dB, converted %+.4f dB, blocks %d / %d%n",
            realError, complexError, real.getBlockCount(), complex.getBlockCount());

        assertEquals(real.getBlockCount(), complex.getBlockCount());
        assertTrue(real.getBlockCount() > 20);
        assertEquals(0.0, realError, 0.01);
        assertEquals(0.0, complexError, 0.01);
    }

    @Test
    public void complexBuffersAreIgnoredByARealInputChannelizer()
    {
        OverlapSaveChannelizer real = OverlapSaveChannelizer.createRealInput(RATE);
        float[] samples = new float[2 * real.getFFTSize() * 2];
        OverlapSaveChannelManager.receive(real, new FloatNativeBuffer(samples, 0, (float)(RATE / 1000)));
        assertEquals(0, real.getBlockCount());
    }
}
