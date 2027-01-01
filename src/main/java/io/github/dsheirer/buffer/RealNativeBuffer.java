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

import io.github.dsheirer.sample.SampleUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.InterleavedComplexSamples;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Buffer of real samples from a tuner that samples a real IF at twice its complex sample rate (see
 * RealSampleConverter).  The overlap-save channelizer reads the real samples directly (getSamples()).  For every other
 * consumer the buffer behaves as a buffer of complex samples at half the real rate: sampleCount() counts complex
 * samples and the iterators convert the real samples to complex samples one chunk at a time, only when they're read.
 *
 * The buffer carries the last real samples of the buffer before it (the history), so that its conversion continues
 * the stream without a transient at each buffer boundary, whichever buffers a consumer reads.
 */
public class RealNativeBuffer extends AbstractNativeBuffer
{
    private static final int CHUNK = 2048;
    private final short[] mSamples;
    private final short[] mHistory;
    private final int mPhase;
    private final float mScale;
    private final float mDcOffset;

    /**
     * Constructs an instance.
     * @param samples real, signed 16 bit, an even count
     * @param history the RealSampleConverter.getHistoryLength() real samples before the first sample, oldest first, or
     * zeros after a break in the stream
     * @param phase index mod 4 of the first sample in the stream: 0 or 2
     * @param scale to apply to the 16-bit samples, for example 1/32768
     * @param dcOffset of the 16-bit samples, which the conversion to complex samples removes
     * @param timestamp of the first sample
     * @param samplesPerMillisecond complex samples per millisecond
     */
    public RealNativeBuffer(short[] samples, short[] history, int phase, float scale, float dcOffset, long timestamp,
                            float samplesPerMillisecond)
    {
        super(timestamp, samplesPerMillisecond);

        if(samples.length % 2 != 0 || (phase & 1) != 0)
        {
            throw new IllegalArgumentException("Sample count and phase must be even");
        }

        mSamples = samples;
        mHistory = history;
        mPhase = phase;
        mScale = scale;
        mDcOffset = dcOffset;
    }

    /**
     * Real samples, signed 16 bit.  Not a copy: don't modify.
     */
    public short[] getSamples()
    {
        return mSamples;
    }

    /**
     * Scale to apply to the 16-bit samples.
     */
    public float getScale()
    {
        return mScale;
    }

    /**
     * Real samples before the first sample that the conversion reads.  Not a copy.
     */
    short[] getHistory()
    {
        return mHistory;
    }

    /**
     * Index mod 4 of the first sample in the stream.
     */
    int getPhase()
    {
        return mPhase;
    }

    /**
     * DC offset of the 16-bit samples that the conversion removes.
     */
    float getDcOffset()
    {
        return mDcOffset;
    }

    /**
     * Number of complex samples: half the number of real samples.
     */
    @Override
    public int sampleCount()
    {
        return mSamples.length / 2;
    }

    /**
     * Converts complex samples starting at the offset.
     */
    private float[] convert(int offset, int count)
    {
        float[] interleaved = new float[2 * count];
        RealSampleConverter.getInstance().convert(mSamples, mHistory, mPhase, mScale, mDcOffset, offset, count,
            interleaved);
        return interleaved;
    }

    private long timestamp(int offset)
    {
        return getSamplesPerMillisecond() > 0 ? getTimestamp() + (long)(offset / getSamplesPerMillisecond()) :
            getTimestamp();
    }

    @Override
    public Iterator<ComplexSamples> iterator()
    {
        return new Iterator<>()
        {
            private int mOffset = 0;

            @Override
            public boolean hasNext()
            {
                return mOffset < sampleCount();
            }

            @Override
            public ComplexSamples next()
            {
                if(!hasNext())
                {
                    throw new NoSuchElementException("No more samples");
                }

                int count = Math.min(CHUNK, sampleCount() - mOffset);
                ComplexSamples samples = SampleUtils.deinterleave(convert(mOffset, count), timestamp(mOffset));
                mOffset += count;
                return samples;
            }
        };
    }

    @Override
    public Iterator<InterleavedComplexSamples> iteratorInterleaved()
    {
        return new Iterator<>()
        {
            private int mOffset = 0;

            @Override
            public boolean hasNext()
            {
                return mOffset < sampleCount();
            }

            @Override
            public InterleavedComplexSamples next()
            {
                if(!hasNext())
                {
                    throw new NoSuchElementException("No more samples");
                }

                int count = Math.min(CHUNK, sampleCount() - mOffset);
                InterleavedComplexSamples samples = new InterleavedComplexSamples(convert(mOffset, count),
                    timestamp(mOffset));
                mOffset += count;
                return samples;
            }
        };
    }
}
