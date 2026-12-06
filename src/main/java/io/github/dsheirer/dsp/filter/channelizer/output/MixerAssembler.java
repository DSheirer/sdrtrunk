/*
 * *****************************************************************************
 * Copyright (C) 2014-2022 Dennis Sheirer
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

import io.github.dsheirer.dsp.gain.complex.ComplexGain;
import io.github.dsheirer.dsp.gain.complex.ComplexGainFactory;
import io.github.dsheirer.dsp.mixer.ComplexMixer;
import io.github.dsheirer.dsp.mixer.ComplexMixerFactory;
import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * Sample assembler for a channel output processor that incorporates a mixer to perform final frequency
 * translation on an extracted channel.
 */
public abstract class MixerAssembler
{
    protected static final int BUFFER_SIZE = 2048;

    /**
     * Largest frequency change that is ramped across a buffer, instead of applied as a step.  This covers the channel
     * frequency error corrections (10 Hz or less per interval).  Larger changes come from a tuner retune or PPM change,
     * where the input moves as a step, so the mixer follows it as a step.
     */
    static final double MAXIMUM_RAMP_FREQUENCY_CHANGE = 50.0;

    /**
     * Length of each fixed frequency segment of a ramp.  This is a multiple of every SIMD lane width, as required by the
     * vector oscillator.
     */
    static final int RAMP_SEGMENT_LENGTH = 64;

    private ComplexMixer mMixer = ComplexMixerFactory.getMixer(0, 0);
    private ComplexGain mGain;
    private boolean mMixing;
    private double mFrequency;

    /**
     * Constructs an instance.
     * @param gain to apply to fully assembled buffers.
     */
    protected MixerAssembler(float gain)
    {
        mGain = ComplexGainFactory.getComplexGain(gain);
    }

    /**
     * Complex samples mixer for this assembler
     */
    protected ComplexMixer getMixer()
    {
        return mMixer;
    }

    /**
     * Sets the mixer frequency, which takes effect with the next assembled buffer.  A small change, such as a channel
     * frequency error correction, ramps linearly across that buffer, and a larger change applies as a step at its start.
     * This should only be invoked on the thread that assembles buffers.
     * @param frequency in hertz
     */
    public void setFrequency(double frequency)
    {
        mFrequency = frequency;
    }

    /**
     * Mixes an assembled buffer to apply the mixer frequency.
     *
     * The mixer output stays phase continuous across frequency changes, but a step change of frequency still spreads
     * the signal broadband, about 110 dB below it for a 3 Hz step.  That's only visible on a channel spectral display
     * with a very strong signal, where each correction interval otherwise shows a rise of the noise floor.  Ramping the
     * change across the buffer in short fixed frequency segments removes it.
     *
     * Mixing starts once the mixer has a frequency and doesn't stop if the frequency later returns to zero, since the
     * oscillator then holds a fixed phase rotation and bypassing it would step the output phase.  Bypassing until the
     * first frequency is set is continuous, since the oscillator starts at zero phase.
     *
     * @param buffer to mix
     * @return mixed buffer, or the same buffer when the mixer isn't in use.
     */
    protected ComplexSamples mix(ComplexSamples buffer)
    {
        double current = mMixer.getFrequency();

        if(mFrequency != current)
        {
            int length = buffer.i().length;

            if(mMixing && Math.abs(mFrequency - current) <= MAXIMUM_RAMP_FREQUENCY_CHANGE &&
                length % RAMP_SEGMENT_LENGTH == 0)
            {
                return ramp(buffer, current, mFrequency);
            }

            mMixer.setFrequency(mFrequency);
        }

        if(!mMixing && mMixer.hasFrequency())
        {
            mMixing = true;
        }

        return mMixing ? mMixer.mix(buffer) : buffer;
    }

    /**
     * Mixes the buffer with the mixer frequency moving linearly from the start frequency to the end frequency, using
     * short segments that each have a fixed frequency.
     */
    private ComplexSamples ramp(ComplexSamples buffer, double start, double end)
    {
        int length = buffer.i().length;
        int segments = length / RAMP_SEGMENT_LENGTH;
        float[] i = new float[length];
        float[] q = new float[length];
        float[] iSegment = new float[RAMP_SEGMENT_LENGTH];
        float[] qSegment = new float[RAMP_SEGMENT_LENGTH];
        float[] iMixed = new float[RAMP_SEGMENT_LENGTH];
        float[] qMixed = new float[RAMP_SEGMENT_LENGTH];

        for(int segment = 0; segment < segments; segment++)
        {
            int offset = segment * RAMP_SEGMENT_LENGTH;
            mMixer.setFrequency(start + (end - start) * (segment + 1) / segments);
            System.arraycopy(buffer.i(), offset, iSegment, 0, RAMP_SEGMENT_LENGTH);
            System.arraycopy(buffer.q(), offset, qSegment, 0, RAMP_SEGMENT_LENGTH);
            mMixer.mix(new ComplexSamples(iSegment, qSegment, 0), iMixed, qMixed);
            System.arraycopy(iMixed, 0, i, offset, RAMP_SEGMENT_LENGTH);
            System.arraycopy(qMixed, 0, q, offset, RAMP_SEGMENT_LENGTH);
        }

        return new ComplexSamples(i, q, buffer.timestamp());
    }

    protected ComplexGain getGain()
    {
        return mGain;
    }

    /**
     * Indicates if this assembler has a buffer ready to dispatch to consumers.
     */
    public abstract boolean hasBuffer();

    /**
     * Access the fully assembled buffer when hasBuffer() indicates that a buffer is ready.
     * @param timestamp to use for the assembled complex samples buffer
     * @return true if a full buffer is assembled and ready.
     */
    public abstract ComplexSamples getBuffer(long timestamp);
}
