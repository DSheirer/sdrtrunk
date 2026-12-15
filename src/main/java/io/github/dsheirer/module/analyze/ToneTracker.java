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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.dsp.fft.ComplexFFT;
import io.github.dsheirer.dsp.fft.ComplexFFTFactory;
import io.github.dsheirer.dsp.window.WindowFactory;
import io.github.dsheirer.dsp.window.WindowType;
import java.util.function.Consumer;

/**
 * Tracks pure audio tones in 8 kHz audio and reports each one as a segment when it ends: its frequency, duration, and
 * the silence (or non-tone audio) before it.
 *
 * Every 10 ms, a 20 ms window is transformed (zero padded for 7.8 Hz bins) and its strongest bin between 280 and 3200
 * Hz is a tone when the bins around it hold at least 80% of the energy in the band.  Consecutive tone frames at the
 * same frequency (within 1.5% or 10 Hz) form a segment.  Speech has harmonics, so it rarely makes pure tones, and noise
 * spreads its energy.
 */
public class ToneTracker
{
    private static final double SAMPLE_RATE = 8000.0;
    private static final int HOP = 80;
    private static final int WINDOW = 160;
    private static final int FFT_SIZE = 1024;
    private static final double LOW_HZ = 280.0;
    private static final double HIGH_HZ = 3200.0;
    private static final double BAND_LOW_HZ = 250.0;
    private static final double BAND_HIGH_HZ = 3400.0;
    private static final double PURITY = 0.8;
    /**
     * Bins either side of the peak counted as the tone: the main lobe of the Hann window
     */
    private static final int TONE_BINS = 14;
    /**
     * Seconds of each frame
     */
    public static final double FRAME_SECONDS = HOP / SAMPLE_RATE;

    private final ComplexFFT mFFT = ComplexFFTFactory.getComplexFFT(FFT_SIZE);
    private final float[] mWindow = WindowFactory.getWindow(WindowType.HANN, WINDOW);
    private final float[] mHistory = new float[WINDOW];
    private int mHistoryCount;
    private int mHistoryPointer;
    private int mHopCount;
    private final Consumer<Segment> mListener;
    private double mSegmentSum;
    private int mSegmentFrames;
    private int mGapFrames;
    private int mGapBeforeSegment;

    /**
     * A tone
     * @param frequency in Hertz
     * @param seconds of the tone
     * @param gapBefore seconds without a tone before this one
     */
    public record Segment(double frequency, double seconds, double gapBefore)
    {
    }

    /**
     * Constructs an instance
     * @param listener for tone segments
     */
    public ToneTracker(Consumer<Segment> listener)
    {
        mListener = listener;
    }

    /**
     * Processes 8 kHz audio
     */
    public void receive(float[] audio)
    {
        for(float sample: audio)
        {
            mHistory[mHistoryPointer] = sample;
            mHistoryPointer = (mHistoryPointer + 1) % WINDOW;

            if(mHistoryCount < WINDOW)
            {
                mHistoryCount++;
            }

            if(++mHopCount == HOP)
            {
                mHopCount = 0;

                if(mHistoryCount == WINDOW)
                {
                    frame(measure());
                }
            }
        }
    }

    /**
     * Ends any tone in progress
     */
    public void flush()
    {
        frame(Double.NaN);
    }

    /**
     * Frequency of the pure tone in the window, or NaN
     */
    private double measure()
    {
        float[] i = new float[FFT_SIZE];
        float[] q = new float[FFT_SIZE];

        //Oldest sample first
        for(int x = 0; x < WINDOW; x++)
        {
            i[x] = mHistory[(mHistoryPointer + x) % WINDOW] * mWindow[x];
        }

        mFFT.forward(i, q);
        double binHz = SAMPLE_RATE / FFT_SIZE;
        int bandLow = (int)Math.ceil(BAND_LOW_HZ / binHz);
        int bandHigh = (int)Math.floor(BAND_HIGH_HZ / binHz);
        int low = (int)Math.ceil(LOW_HZ / binHz);
        int high = (int)Math.floor(HIGH_HZ / binHz);
        double[] power = new double[bandHigh + 2];
        double total = 0.0;

        for(int x = bandLow - 1; x <= bandHigh + 1; x++)
        {
            power[x] = (double)i[x] * i[x] + (double)q[x] * q[x];

            if(x >= bandLow && x <= bandHigh)
            {
                total += power[x];
            }
        }

        int peak = low;

        for(int x = low; x <= high; x++)
        {
            if(power[x] > power[peak])
            {
                peak = x;
            }
        }

        if(total <= 0)
        {
            return Double.NaN;
        }

        double tone = 0.0;

        for(int x = Math.max(bandLow, peak - TONE_BINS); x <= Math.min(bandHigh, peak + TONE_BINS); x++)
        {
            tone += power[x];
        }

        if(tone < total * PURITY)
        {
            return Double.NaN;
        }

        //Parabolic interpolation of the peak on the log power
        double alpha = Math.log(Math.max(power[peak - 1], 1E-30));
        double beta = Math.log(Math.max(power[peak], 1E-30));
        double gamma = Math.log(Math.max(power[peak + 1], 1E-30));
        double denominator = alpha - 2.0 * beta + gamma;
        double offset = denominator != 0 ? 0.5 * (alpha - gamma) / denominator : 0.0;
        return (peak + Math.max(-0.5, Math.min(0.5, offset))) * binHz;
    }

    /**
     * Adds a frame's tone frequency, or NaN for no tone, to the current segment
     */
    private void frame(double frequency)
    {
        if(mSegmentFrames > 0)
        {
            double mean = mSegmentSum / mSegmentFrames;

            if(!Double.isNaN(frequency) && Math.abs(frequency - mean) <= Math.max(10.0, mean * 0.015))
            {
                mSegmentSum += frequency;
                mSegmentFrames++;
                return;
            }

            //A tone needs at least two frames; one tone frame is part of the gap
            if(mSegmentFrames >= 2)
            {
                mListener.accept(new Segment(mean, mSegmentFrames * FRAME_SECONDS,
                    mGapBeforeSegment * FRAME_SECONDS));
                mGapFrames = 0;
            }
            else
            {
                mGapFrames = mGapBeforeSegment + 1;
            }

            mSegmentSum = 0.0;
            mSegmentFrames = 0;
        }

        if(Double.isNaN(frequency))
        {
            mGapFrames++;
        }
        else
        {
            mGapBeforeSegment = mGapFrames;
            mSegmentSum = frequency;
            mSegmentFrames = 1;
        }
    }
}
