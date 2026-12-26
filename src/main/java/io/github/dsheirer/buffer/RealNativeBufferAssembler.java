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

import java.util.Arrays;

/**
 * Creates the real sample buffers of a tuner's sample stream, each carrying the end of the buffer before it and its
 * phase in the stream, so that their conversion to complex samples is continuous (see RealSampleConverter).  Used on
 * the tuner's sample thread only.  Also estimates the ADC's DC offset, smoothed from buffer to buffer, for the
 * conversion to remove.
 */
public class RealNativeBufferAssembler
{
    private final float mScale;
    private final int mHistoryLength = RealSampleConverter.getInstance().getHistoryLength();
    //Smoothing of the per-buffer DC estimate: buffers are about 6.5 ms at 10 MS/s
    private static final float DC_SMOOTHING = 0.1f;
    private short[] mHistory;
    private int mPhase;
    private float mDcOffset;

    /**
     * Constructs an instance.
     * @param scale to apply to the 16-bit samples
     */
    public RealNativeBufferAssembler(float scale)
    {
        mScale = scale;
    }

    /**
     * Restarts the stream, for example when the tuner starts streaming.
     */
    public void reset()
    {
        mHistory = null;
        mPhase = 0;
        mDcOffset = 0.0f;
    }

    /**
     * Creates the next buffer of the stream.
     * @param samples real, signed 16 bit, an even count
     * @param discontinuity true if samples were lost before this buffer, which restarts the conversion
     * @param timestamp of the first sample
     * @param samplesPerMillisecond complex samples per millisecond
     * @return buffer
     */
    public RealNativeBuffer next(short[] samples, boolean discontinuity, long timestamp, float samplesPerMillisecond)
    {
        long sum = 0;

        for(short sample : samples)
        {
            sum += sample;
        }

        float mean = samples.length > 0 ? (float)sum / samples.length : 0.0f;

        if(mHistory == null)
        {
            mDcOffset = mean;
        }
        else
        {
            mDcOffset += DC_SMOOTHING * (mean - mDcOffset);
        }

        if(mHistory == null || discontinuity)
        {
            //Restart from the DC level rather than from zero, which keeps the restart transient small
            mHistory = new short[mHistoryLength];
            Arrays.fill(mHistory, (short)Math.round(mDcOffset));
            mPhase = 0;
        }

        RealNativeBuffer buffer = new RealNativeBuffer(samples, mHistory, mPhase, mScale, mDcOffset, timestamp,
            samplesPerMillisecond);

        short[] next = new short[mHistoryLength];

        if(samples.length >= mHistoryLength)
        {
            System.arraycopy(samples, samples.length - mHistoryLength, next, 0, mHistoryLength);
        }
        else
        {
            System.arraycopy(mHistory, samples.length, next, 0, mHistoryLength - samples.length);
            System.arraycopy(samples, 0, next, mHistoryLength - samples.length, samples.length);
        }

        mHistory = next;
        mPhase = (mPhase + samples.length) & 3;
        return buffer;
    }
}
