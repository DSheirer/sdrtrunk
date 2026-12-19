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

import io.github.dsheirer.dsp.window.WindowFactory;

/**
 * Converts real samples from a tuner that samples a real IF at twice its complex sample rate, with the tuner's center
 * at a quarter of the real sample rate and the spectrum inverted (Airspy R2 and Mini), to complex samples at half the
 * real sample rate, with the same orientation and scale as the tuner's IQ mode.
 *
 * The real samples are shifted down by a quarter of the real sample rate, which is a multiplication by j^n, then
 * low-pass filtered with a half-band filter and decimated by 2.  With the half-band filter's zero taps, each complex
 * output takes its inphase part from the center tap alone (a delay) on the even samples, and its quadrature part from
 * the half-band's other taps on the odd samples.  The j^n multiplication reduces to the sign sequence +, +, -, - on
 * the real samples, from the sample's index mod 4 in the stream.
 *
 * The ADC's DC offset is removed first, from an estimate that the caller provides (see RealNativeBufferAssembler).
 *
 * The conversion is stateless: each complex sample depends only on the real samples before it, so a buffer that
 * carries the last getHistoryLength() real samples of the buffer before it can be converted in any order and in any
 * part, with the same result as converting the whole stream.
 *
 * Used only where a consumer of real sample buffers needs complex samples, for example the spectrum display and the
 * baseband recorder.  The overlap-save channelizer reads the real samples directly.
 */
public class RealSampleConverter
{
    /**
     * Half-band filter length (4m + 3) and Kaiser window attenuation.  The image of a signal at a fraction f of the
     * complex sample rate is below -100 dB to |f| = 0.44 and -89 dB at 0.45, with flat gain, against about -62 dB
     * inside 0.425, -37.5 dB at 0.44 and -28 dB at 0.45 for libairspy's IQ conversion.
     */
    public static final int FILTER_LENGTH = 127;
    public static final float FILTER_ATTENUATION = 100.0f;
    private static final RealSampleConverter INSTANCE = new RealSampleConverter(FILTER_LENGTH, FILTER_ATTENUATION);

    private final int mHistory;
    private final int mCenter;
    private final float[] mTaps;

    /**
     * Constructs an instance.
     * @param length of the half-band filter, 4m + 3
     * @param attenuation of the Kaiser window, in dB
     */
    public RealSampleConverter(int length, float attenuation)
    {
        if((length - 3) % 4 != 0)
        {
            throw new IllegalArgumentException("Half-band filter length must be 4m + 3");
        }

        mHistory = length - 1;
        mCenter = length / 2;
        float[] window = WindowFactory.getKaiser(length, attenuation);
        double[] halfBand = new double[length];
        double sum = 0.0;

        //Half-band: center tap 0.5, zero taps at even offsets from the center, the windowed sinc at odd offsets, which
        //are the even indices since the center index is odd
        for(int x = 0; x < length; x += 2)
        {
            int offset = x - mCenter;
            halfBand[x] = Math.sin(offset * Math.PI / 2) / (offset * Math.PI) * window[x];
            sum += halfBand[x];
        }

        //Taps other than the center sum to 0.5 for unity gain at DC.  Scaled by 2, since the shift halves the amplitude
        //of a real signal, which matches the IQ mode's scaling (see AirspyTunerController).
        mTaps = new float[(length + 1) / 2];

        for(int x = 0; x < mTaps.length; x++)
        {
            mTaps[x] = (float)(2.0 * halfBand[2 * x] * 0.5 / sum);
        }
    }

    /**
     * Shared instance with the default filter.  Thread-safe: the conversion keeps no state.
     */
    public static RealSampleConverter getInstance()
    {
        return INSTANCE;
    }

    /**
     * Number of real samples before the first sample of a buffer that the conversion of the buffer's first complex
     * samples reads.
     */
    public int getHistoryLength()
    {
        return mHistory;
    }

    /**
     * Converts part of a buffer of real samples to interleaved complex samples.
     * @param samples of the buffer, real, signed 16 bit
     * @param history the getHistoryLength() real samples before the buffer's first sample, oldest first, or zeros
     * @param phase index mod 4 of the buffer's first sample in the stream, which must be 0 or 2
     * @param scale to apply to the 16-bit samples, for example 1/32768
     * @param dcOffset to remove from the 16-bit samples: the ADC's DC offset, which the shift would otherwise put at
     * the edge of the complex band (half the complex sample rate) at full amplitude
     * @param offset of the first complex sample to produce: complex sample m is made from real samples up to 2m + 1
     * @param count of complex samples to produce
     * @param output receives 2 * count interleaved I/Q values
     */
    public void convert(short[] samples, short[] history, int phase, float scale, float dcOffset, int offset, int count,
                        float[] output)
    {
        if(history.length != mHistory || (phase & 1) != 0)
        {
            throw new IllegalArgumentException("History length must be " + mHistory + " and the phase even");
        }

        //Signed, scaled real samples w[n] = (x[n] - dc) * (+, +, -, -)[n mod 4], for n = first - history .. last
        int first = 2 * offset;
        int end = first + 2 * count;
        int start = first - mHistory;
        float[] w = new float[end - start];

        for(int n = start; n < end; n++)
        {
            short sample = n >= 0 ? samples[n] : history[mHistory + n];
            float sign = ((n + phase) & 2) == 0 ? scale : -scale;
            w[n - start] = (sample - dcOffset) * sign;
        }

        final float[] taps = mTaps;
        final int half = taps.length / 2;

        for(int m = 0; m < count; m++)
        {
            //Newest real sample of this output is 2m + 1, relative to the buffer's first produced sample
            int newest = 2 * m + 1 + mHistory;
            output[2 * m] = w[newest - mCenter];
            float q = 0.0f;
            int oldest = newest - mHistory;

            //Symmetric taps: fold the oldest and newest samples of each pair
            for(int k = 0; k < half; k++)
            {
                q += taps[k] * (w[oldest + 2 * k] + w[newest - 2 * k]);
            }

            output[2 * m + 1] = q;
        }
    }
}
