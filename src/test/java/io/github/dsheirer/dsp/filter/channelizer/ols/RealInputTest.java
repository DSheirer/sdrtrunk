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
 * Real input to the overlap-save channelizer, against the expected amplitude and against the complex input path fed by
 * the Java real to complex converter (RealNativeBuffer).
 */
public class RealInputTest
{
    private static final float INT16_SCALE = 1.0f / 32768.0f;
    private static final double TONE_OFFSET = 1234.5;

    /**
     * One real tone, placed where the Airspy puts a signal at complex offset f: at a quarter of the real rate minus f.
     */
    private static short[] tone(double complexRate, double frequency, double amplitude, int length)
    {
        double realRate = 2.0 * complexRate;
        double f = realRate / 4.0 - frequency;
        short[] samples = new short[length];

        for(int n = 0; n < length; n++)
        {
            samples[n] = (short)Math.round(amplitude * Math.cos(2.0 * Math.PI * f * n / realRate + 0.3));
        }

        return samples;
    }

    private static class Run
    {
        final OverlapSaveChannelizer mChannelizer;
        final List<SignalTools.Collector> mCollectors = new ArrayList<>();

        Run(OverlapSaveChannelizer channelizer, double[] offsets)
        {
            mChannelizer = channelizer;
            List<Listener<ComplexSamples>> listeners = new ArrayList<>();
            long[] frequencies = new long[offsets.length];

            for(int x = 0; x < offsets.length; x++)
            {
                SignalTools.Collector collector = new SignalTools.Collector();
                mCollectors.add(collector);
                listeners.add(collector);
                frequencies[x] = Math.round(offsets[x]);
            }

            new ChannelizerPaths.OverlapSave(channelizer, 0, frequencies, ChannelizerPaths.Output.DECODER_INPUT,
                DecoderSpec.P25_LSM, listeners);
        }

        /**
         * Fit of the tone at TONE_OFFSET from the channel center: {amplitude, residual power / signal power}.
         */
        double[] fit(int channel)
        {
            double rate = mChannelizer.getBinWidth() * Math.round(DecoderSpec.DECODER_INPUT_RATE /
                mChannelizer.getBinWidth());
            double[][] samples = mCollectors.get(channel).get();
            int skip = samples[0].length / 4;
            double[][] tail = new double[][]{java.util.Arrays.copyOfRange(samples[0], skip, samples[0].length),
                java.util.Arrays.copyOfRange(samples[1], skip, samples[1].length)};
            double[][] fit = SignalTools.fit(tail, skip, rate, new double[]{TONE_OFFSET});
            double amplitude = Math.hypot(fit[0][0], fit[0][1]);
            return new double[]{amplitude, fit[1][0] / Math.max(fit[1][1], 1E-300)};
        }

        double power(int channel)
        {
            double[][] samples = mCollectors.get(channel).get();
            int skip = samples[0].length / 4;
            double power = 0.0;

            for(int n = skip; n < samples[0].length; n++)
            {
                power += samples[0][n] * samples[0][n] + samples[1][n] * samples[1][n];
            }

            return power / (samples[0].length - skip);
        }
    }

    private static Run real(double rate, double[] offsets, short[] samples)
    {
        Run run = new Run(OverlapSaveChannelizer.createRealInput(rate), offsets);

        //Buffers of 131,072 real samples, as libairspy delivers them
        for(int x = 0; x < samples.length; x += 131072)
        {
            int length = Math.min(131072, samples.length - x);
            run.mChannelizer.receiveReal(samples, x, length, INT16_SCALE, (long)(x / 2 / rate * 1000));
        }

        return run;
    }

    private static Run converted(double rate, double[] offsets, short[] samples)
    {
        Run run = new Run(OverlapSaveChannelizer.create(rate), offsets);
        RealNativeBufferAssembler assembler = new RealNativeBufferAssembler(INT16_SCALE);

        for(int x = 0; x < samples.length; x += 131072)
        {
            short[] buffer = Arrays.copyOfRange(samples, x, Math.min(samples.length, x + 131072));
            OverlapSaveChannelManager.receive(run.mChannelizer, assembler.next(buffer, false,
                (long)(x / 2 / rate * 1000), (float)(rate / 1000)));
        }

        return run;
    }

    @Test
    public void spectrumIsInCenteredOrder()
    {
        OverlapSaveChannelizer channelizer = OverlapSaveChannelizer.createRealInput(2_500_000);
        assertTrue(channelizer.isRealInput());
        assertEquals(channelizer.getFFTSize() / 2, channelizer.getSpectrumOrigin());
        assertEquals(0, OverlapSaveChannelizer.create(2_500_000).getSpectrumOrigin());
    }

    /**
     * A tone lands in the channel at its complex offset, at its full amplitude (the scale of the tuners' IQ modes) and
     * with the same amplitude as through the Java converter and a complex input channelizer, and nothing lands in the
     * image channel.  Checked across the band, at the Airspy and HydraSDR rates.
     */
    @Test
    public void toneAmplitudeMatchesAndHasNoImage()
    {
        for(double rate : new double[]{2_500_000, 10_000_000})
        {
            for(double fraction : new double[]{-0.40, -0.21, 0.013, 0.17, 0.42})
            {
                double offset = Math.round(rate * fraction / 12500.0) * 12500.0;
                double frequency = offset + TONE_OFFSET;
                short[] samples = tone(rate, frequency, 30000, (int)(2 * rate * 0.3) / 4 * 4);
                double[] offsets = {offset, -offset};
                Run real = real(rate, offsets, samples);
                Run converted = converted(rate, offsets, samples);

                double[] realFit = real.fit(0);
                double[] convertedFit = converted.fit(0);
                double amplitude = 20.0 * Math.log10(realFit[0] / (30000 * INT16_SCALE));
                double ratio = 20.0 * Math.log10(realFit[0] / convertedFit[0]);
                double residual = 10.0 * Math.log10(realFit[1]);
                double image = 10.0 * Math.log10(real.power(1) / (realFit[0] * realFit[0]));
                double convertedImage = 10.0 * Math.log10(converted.power(1) / (convertedFit[0] * convertedFit[0]));
                System.out.printf("rate %.1f MS/s offset %+9.0f Hz: amplitude %+.4f dB, real/converted %+.4f dB, " +
                    "real residual %.1f dB, image real %.1f dB, converted %.1f dB%n", rate / 1E6, offset, amplitude,
                    ratio, residual, image, convertedImage);

                assertEquals(0.0, amplitude, 0.02, "amplitude");
                assertEquals(0.0, ratio, 0.02, "amplitude against the converted path");
                assertTrue(residual < -110, "real input residual " + residual);
                assertTrue(image < -110, "real input image " + image);
            }
        }
    }

    /**
     * The tone's phase runs on without a step across block boundaries (the residual of a single tone fit over many
     * blocks), which checks the even hop and the (-1)^n sequence from block to block.
     */
    @Test
    public void phaseIsContinuousAcrossBlocks()
    {
        double rate = 2_500_000;
        double offset = 312_500 + 37 * 40; //a center bin that is not a multiple of the overlap factor
        short[] samples = tone(rate, offset + TONE_OFFSET, 30000, (int)(2 * rate * 1.0) / 4 * 4);
        Run real = real(rate, new double[]{offset}, samples);
        double[] fit = real.fit(0);
        double residual = 10.0 * Math.log10(fit[1]);
        System.out.printf("phase continuity over %d blocks: residual %.1f dB%n", real.mChannelizer.getBlockCount(),
            residual);
        assertTrue(real.mChannelizer.getBlockCount() > 30);
        assertTrue(residual < -110, "residual " + residual);
    }
}
