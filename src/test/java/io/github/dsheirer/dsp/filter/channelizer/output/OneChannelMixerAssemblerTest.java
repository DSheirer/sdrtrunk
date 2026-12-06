/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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
package io.github.dsheirer.dsp.filter.channelizer.output;

import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.vector.calibrate.CalibrationManager;
import io.github.dsheirer.vector.calibrate.CalibrationType;
import io.github.dsheirer.vector.calibrate.Implementation;
import org.jtransforms.fft.DoubleFFT_1D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the one channel mixer assembler output stays phase continuous across frequency changes, and that a
 * small frequency correction doesn't spread the signal across the channel.
 */
public class OneChannelMixerAssemblerTest
{
    private static final double SAMPLE_RATE = 25_000.0;
    private static final Implementation[] IMPLEMENTATIONS = {Implementation.SCALAR, Implementation.VECTOR_SIMD_PREFERRED};

    /**
     * Creates an assembler whose mixer uses the oscillator implementation.
     */
    private static OneChannelMixerAssembler create(Implementation implementation)
    {
        CalibrationManager manager = CalibrationManager.getInstance();

        try
        {
            manager.setImplementationOverride(CalibrationType.OSCILLATOR_COMPLEX, implementation);
            manager.setImplementationOverride(CalibrationType.MIXER_COMPLEX, implementation);
            OneChannelMixerAssembler assembler = new OneChannelMixerAssembler(1.0f);
            assembler.getMixer().setSampleRate(SAMPLE_RATE);
            return assembler;
        }
        finally
        {
            manager.setImplementationOverride(CalibrationType.OSCILLATOR_COMPLEX, null);
            manager.setImplementationOverride(CalibrationType.MIXER_COMPLEX, null);
        }
    }

    /**
     * Assembles one buffer of a constant unit sample, so that the output is the mixer's oscillator.
     */
    private static ComplexSamples assemble(OneChannelMixerAssembler assembler)
    {
        while(!assembler.hasBuffer())
        {
            assembler.receive(1.0f, 0.0f);
        }

        return assembler.getBuffer(0);
    }

    /**
     * Largest amount by which the sample to sample rotation of the buffer, including from the last sample of the
     * previous buffer, falls outside the rotations for the range of frequencies from the previous to the new frequency.
     */
    private static double rotationError(ComplexSamples previous, ComplexSamples buffer, double previousFrequency,
                                        double frequency)
    {
        double minimum = 2.0 * Math.PI * Math.min(previousFrequency, frequency) / SAMPLE_RATE;
        double maximum = 2.0 * Math.PI * Math.max(previousFrequency, frequency) / SAMPLE_RATE;
        int last = previous.i().length - 1;
        double previousPhase = Math.atan2(previous.q()[last], previous.i()[last]);
        double error = 0.0;

        for(int x = 0; x < buffer.i().length; x++)
        {
            double phase = Math.atan2(buffer.q()[x], buffer.i()[x]);
            double rotation = Math.IEEEremainder(phase - previousPhase, 2.0 * Math.PI);
            error = Math.max(error, Math.max(minimum - rotation, rotation - maximum));
            previousPhase = phase;
        }

        return error;
    }

    /**
     * Test: frequency changes, small or large and including through zero, where the mixer formerly was bypassed, don't
     * step the phase.
     */
    @Test
    void frequencyChangesArePhaseContinuous()
    {
        for(Implementation implementation: IMPLEMENTATIONS)
        {
            frequencyChangesArePhaseContinuous(implementation);
        }
    }

    private static void frequencyChangesArePhaseContinuous(Implementation implementation)
    {
        OneChannelMixerAssembler assembler = create(implementation);
        ComplexSamples previous = assemble(assembler);
        double previousFrequency = 0.0;

        for(double frequency: new double[]{3, 1_234, 1_244, 0, -3, 0, 7, -6_250, -6_247})
        {
            assembler.setFrequency(frequency);
            ComplexSamples buffer = assemble(assembler);
            double error = rotationError(previous, buffer, previousFrequency, frequency);
            assertTrue(error < 1e-4, implementation + " phase error at change to " + frequency + " Hz: " + error);
            previous = buffer;
            previousFrequency = frequency;
        }
    }

    /**
     * Test: a 3 Hz frequency correction, the size the channel frequency error manager typically applies, keeps the
     * spectrum of a tone clean away from the tone, for a window that spans the change.
     */
    @Test
    void frequencyCorrectionStopBand()
    {
        for(Implementation implementation: IMPLEMENTATIONS)
        {
            frequencyCorrectionStopBand(implementation);
        }
    }

    private static void frequencyCorrectionStopBand(Implementation implementation)
    {
        OneChannelMixerAssembler assembler = create(implementation);
        assembler.setFrequency(2_000);
        assemble(assembler);
        ComplexSamples before = assemble(assembler);
        assembler.setFrequency(2_003);
        ComplexSamples after = assemble(assembler);

        int length = before.i().length * 2;
        double[] samples = new double[length * 2];

        for(int x = 0; x < length; x++)
        {
            ComplexSamples buffer = x < before.i().length ? before : after;
            int index = x % before.i().length;
            double window = 0.35875 - 0.48829 * Math.cos(2.0 * Math.PI * x / (length - 1)) +
                0.14128 * Math.cos(4.0 * Math.PI * x / (length - 1)) -
                0.01168 * Math.cos(6.0 * Math.PI * x / (length - 1));
            samples[2 * x] = buffer.i()[index] * window;
            samples[2 * x + 1] = buffer.q()[index] * window;
        }

        new DoubleFFT_1D(length).complexForward(samples);

        double peak = 0.0;
        double stopBand = 0.0;

        for(int bin = 0; bin < length; bin++)
        {
            double power = samples[2 * bin] * samples[2 * bin] + samples[2 * bin + 1] * samples[2 * bin + 1];
            double frequency = (bin < length / 2 ? bin : bin - length) * SAMPLE_RATE / length;
            peak = Math.max(peak, power);

            if(Math.abs(frequency - 2_000) > 2_000)
            {
                stopBand = Math.max(stopBand, power);
            }
        }

        double stopBandDb = 10.0 * Math.log10(stopBand / peak);
        System.out.println(implementation + " stop band across a 3 Hz correction: " + stopBandDb + " dB");
        assertTrue(stopBandDb < -120.0, "Stop band across a 3 Hz correction: " + stopBandDb + " dB");
    }
}
