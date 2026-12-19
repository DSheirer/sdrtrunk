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
package io.github.dsheirer.buffer;

import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.InterleavedComplexSamples;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real sample buffers, their assembly from a tuner's sample stream and their conversion to complex samples.
 */
public class RealNativeBufferTest
{
    private static final float SCALE = 1.0f / 32768.0f;
    private static final RealSampleConverter CONVERTER = RealSampleConverter.getInstance();
    private static final int HISTORY = CONVERTER.getHistoryLength();
    private static final int BUFFER = 131072;

    /**
     * Real tone where the Airspy and HydraSDR put a signal at complex frequency f (as a fraction of the complex sample
     * rate): at a quarter of the real sample rate minus f.
     */
    private static short[] tone(double fraction, double amplitude, double dc, int length)
    {
        double f = 0.25 - fraction / 2.0;
        short[] samples = new short[length];

        for(int n = 0; n < length; n++)
        {
            samples[n] = (short)Math.round(dc + amplitude * Math.cos(2.0 * Math.PI * f * n + 0.7));
        }

        return samples;
    }

    /**
     * Converts a stream with the converter directly, in buffers that carry the end of the buffer before them.
     */
    private static float[] convertInBuffers(short[] stream, int bufferLength, float dcOffset)
    {
        float[] output = new float[stream.length];
        short[] history = new short[HISTORY];

        for(int x = 0; x < stream.length; x += bufferLength)
        {
            int length = Math.min(bufferLength, stream.length - x);
            short[] samples = Arrays.copyOfRange(stream, x, x + length);
            float[] converted = new float[length];
            CONVERTER.convert(samples, history, x & 3, SCALE, dcOffset, 0, length / 2, converted);
            System.arraycopy(converted, 0, output, x, length);

            short[] next = new short[HISTORY];
            int fromStream = Math.min(HISTORY, x + length);
            System.arraycopy(stream, x + length - fromStream, next, HISTORY - fromStream, fromStream);
            history = next;
        }

        return output;
    }

    /**
     * Converts a stream as the tuner controllers do: buffers from a RealNativeBufferAssembler, read through the
     * buffers' iterators.
     */
    private static float[] convertAssembled(short[] stream, int bufferLength)
    {
        float[] output = new float[stream.length];
        RealNativeBufferAssembler assembler = new RealNativeBufferAssembler(SCALE);
        int pointer = 0;

        for(int x = 0; x < stream.length; x += bufferLength)
        {
            short[] samples = Arrays.copyOfRange(stream, x, Math.min(stream.length, x + bufferLength));
            Iterator<InterleavedComplexSamples> iterator = assembler.next(samples, false, 0, 0).iteratorInterleaved();

            while(iterator.hasNext())
            {
                float[] chunk = iterator.next().samples();
                System.arraycopy(chunk, 0, output, pointer, chunk.length);
                pointer += chunk.length;
            }
        }

        return output;
    }

    /**
     * Least squares amplitude of a complex tone at frequency (fraction of the sample rate), from the second quarter of
     * the samples on.  Returns {amplitude, residual power relative to the tone power}.
     */
    private static double[] fit(float[] interleaved, double fraction)
    {
        int length = interleaved.length / 2;
        int start = length / 4;
        double re = 0, im = 0;

        for(int n = start; n < length; n++)
        {
            double angle = -2.0 * Math.PI * fraction * n;
            re += interleaved[2 * n] * Math.cos(angle) - interleaved[2 * n + 1] * Math.sin(angle);
            im += interleaved[2 * n] * Math.sin(angle) + interleaved[2 * n + 1] * Math.cos(angle);
        }

        re /= (length - start);
        im /= (length - start);
        double residual = 0;

        for(int n = start; n < length; n++)
        {
            double angle = 2.0 * Math.PI * fraction * n;
            double ei = interleaved[2 * n] - (re * Math.cos(angle) - im * Math.sin(angle));
            double eq = interleaved[2 * n + 1] - (re * Math.sin(angle) + im * Math.cos(angle));
            residual += ei * ei + eq * eq;
        }

        double amplitude = Math.hypot(re, im);
        return new double[]{amplitude, residual / (length - start) / (amplitude * amplitude)};
    }

    @Test
    public void sampleCountIsComplex()
    {
        RealNativeBuffer buffer = new RealNativeBuffer(new short[BUFFER], new short[HISTORY], 0, SCALE, 0, 0, 10000);
        assertEquals(BUFFER / 2, buffer.sampleCount());
        int count = 0;

        for(Iterator<ComplexSamples> iterator = buffer.iterator(); iterator.hasNext(); )
        {
            count += iterator.next().i().length;
        }

        assertEquals(BUFFER / 2, count);
    }

    /**
     * Each chunk's timestamp is the buffer's timestamp plus the chunk's offset in complex samples.
     */
    @Test
    public void chunkTimestampsAdvanceWithTheComplexSampleCount()
    {
        float samplesPerMillisecond = 10000.0f;
        RealNativeBuffer buffer = new RealNativeBuffer(new short[BUFFER], new short[HISTORY], 0, SCALE, 0, 5000,
            samplesPerMillisecond);
        int offset = 0;

        for(Iterator<InterleavedComplexSamples> iterator = buffer.iteratorInterleaved(); iterator.hasNext(); )
        {
            InterleavedComplexSamples samples = iterator.next();
            assertEquals(5000 + (long)(offset / samplesPerMillisecond), samples.timestamp(), "offset " + offset);
            offset += samples.samples().length / 2;
        }
    }

    /**
     * A tone comes out at its complex frequency, at its full amplitude (the scale of the tuners' IQ modes) to the band
     * edge, with its image near the 16-bit floor.
     */
    @Test
    public void toneOrientationAmplitudeAndImage()
    {
        for(double fraction : new double[]{-0.45, -0.40, -0.17, 0.0123, 0.21, 0.38, 0.43})
        {
            float[] converted = convertAssembled(tone(fraction, 30000, 0, 8 * BUFFER), BUFFER);
            double[] tone = fit(converted, fraction);
            double amplitude = 20 * Math.log10(tone[0] / (30000 * SCALE));
            double residual = 10 * Math.log10(tone[1]);
            double image = 20 * Math.log10(fit(converted, -fraction)[0] / tone[0]);
            System.out.printf("tone %+.4f: amplitude %+.4f dB, residual %.1f dB, image %.1f dB%n", fraction, amplitude,
                residual, image);

            assertEquals(0.0, amplitude, 0.01, "amplitude");
            assertTrue(image < -85, "image " + image);
            assertTrue(residual < -85, "residual " + residual);
        }
    }

    /**
     * The ADC's DC offset, which the shift puts at the edge of the complex band, is removed.  Without the removal it
     * would come out at full amplitude.
     */
    @Test
    public void dcOffsetIsRemoved()
    {
        double dc = 800;
        short[] stream = tone(0.1, 20000, dc, 8 * BUFFER);
        float[] converted = convertAssembled(stream, BUFFER);
        double edge = 20 * Math.log10(fit(converted, 0.5)[0] / (dc * SCALE));
        double without = 20 * Math.log10(fit(convertInBuffers(stream, BUFFER, 0), 0.5)[0] / (dc * SCALE));
        double amplitude = 20 * Math.log10(fit(converted, 0.1)[0] / (20000 * SCALE));
        System.out.printf("DC at the band edge relative to the DC offset: removed %.1f dB, not removed %.1f dB%n", edge,
            without);

        assertTrue(edge < -60, "DC at the band edge " + edge);
        assertEquals(0.0, without, 0.1, "the DC offset is at the band edge at full amplitude without the removal");
        assertEquals(0.0, amplitude, 0.01, "tone amplitude");
    }

    /**
     * Converting buffers that carry their history and phase gives the same samples as converting the whole stream as
     * one buffer, whatever the buffer length (a multiple of 2).
     */
    @Test
    public void buffersWithHistoryConvertLikeOneStream()
    {
        Random random = new Random(3);
        short[] stream = new short[6 * 4096];

        for(int x = 0; x < stream.length; x++)
        {
            stream[x] = (short)(random.nextGaussian() * 4000);
        }

        float[] whole = convertInBuffers(stream, stream.length, 12.5f);

        for(int length : new int[]{4096, 4098, 1026, 8190, 50})
        {
            assertArrayEquals(whole, convertInBuffers(stream, length, 12.5f), "buffer length " + length);
        }
    }

    /**
     * The assembler gives each buffer the end of the stream before it as history and the index mod 4 of its first
     * sample, restarts both after a discontinuity or a reset, and tracks the DC offset.
     */
    @Test
    public void assemblerCarriesHistoryPhaseAndDcOffset()
    {
        Random random = new Random(5);
        RealNativeBufferAssembler assembler = new RealNativeBufferAssembler(SCALE);
        List<Short> stream = new ArrayList<>();
        int[] lengths = {4096, 50, 1026, 4098, 8190};

        for(int b = 0; b < 20; b++)
        {
            short[] samples = new short[lengths[b % lengths.length]];

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = (short)(300 + random.nextGaussian() * 2000);
            }

            RealNativeBuffer buffer = assembler.next(samples, false, 0, 0);

            if(b > 0)
            {
                short[] expected = new short[HISTORY];

                for(int x = 0; x < HISTORY; x++)
                {
                    expected[x] = stream.get(stream.size() - HISTORY + x);
                }

                assertArrayEquals(expected, buffer.getHistory(), "history of buffer " + b);
            }

            assertEquals(stream.size() & 3, buffer.getPhase(), "phase of buffer " + b);

            for(short sample : samples)
            {
                stream.add(sample);
            }
        }

        RealNativeBuffer last = assembler.next(new short[4096], false, 0, 0);
        assertEquals(300, last.getDcOffset(), 60, "DC offset estimate");

        short[] samples = new short[4096];
        Arrays.fill(samples, (short)300);
        RealNativeBuffer afterGap = assembler.next(samples, true, 0, 0);
        assertEquals(0, afterGap.getPhase(), "phase after a discontinuity");
        short level = afterGap.getHistory()[0];

        for(short sample : afterGap.getHistory())
        {
            assertEquals(level, sample, "history after a discontinuity is the DC level");
        }

        assembler.reset();
        RealNativeBuffer afterReset = assembler.next(samples, false, 0, 0);
        assertEquals(0, afterReset.getPhase(), "phase after a reset");
        assertEquals(300, afterReset.getDcOffset(), 0.001, "DC offset after a reset is the first buffer's mean");
        assertEquals(300, afterReset.getHistory()[0], "history after a reset is the DC level");
    }
}
