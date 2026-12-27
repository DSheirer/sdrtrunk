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
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.text.DecimalFormat;

/**
 * Surveys the full tuner (or recording) bandwidth around the analyzed frequency, to tell whether the analyzed channel
 * is part of a signal much wider than a land mobile radio channel: LTE, digital TV, Wi-Fi, DAB or another OFDM or spread
 * spectrum signal.  A channel inside such a signal sees only noise-like samples that fill its passband.
 *
 * The survey averages the power spectrum of a few frames at about 1.2 kHz resolution, finds the noise floor as the mode
 * of the spectrum's level histogram, and grows the occupied region outwards from the analyzed frequency while the
 * smoothed spectrum stays 6 dB above the floor, across dips of up to 20 kHz.  A region much wider than a channel
 * with a flat top is a wideband signal; its width names the likely kind.
 */
public class WidebandSurvey
{
    private static final DecimalFormat MHZ_FORMAT = new DecimalFormat("0.00");
    private static final int FRAMES = 32;
    private static final double RESOLUTION_HZ = 1250.0;
    private static final double SIGNAL_DB = 6.0;
    private static final double GAP_HZ = 20000.0;
    private static final double SMOOTHING_HZ = 10000.0;
    /**
     * Least width of a wideband signal
     */
    public static final double WIDEBAND_HZ = 200000.0;

    private final double mSampleRate;
    private final double mTargetOffset;
    private final int mSize;
    private final ComplexFFT mFFT;
    private final float[] mWindow;
    private final float[] mFrameI;
    private final float[] mFrameQ;
    private final double[] mSpectrum;
    private int mFramePointer;
    private volatile int mFrames;
    private double[] mSmoothed;
    private double mFloor;

    /**
     * Constructs an instance
     * @param sampleRate of the wideband samples
     * @param targetOffset of the analyzed frequency from the center of the samples, in Hertz
     */
    public WidebandSurvey(double sampleRate, double targetOffset)
    {
        mSampleRate = sampleRate;
        mTargetOffset = targetOffset;
        int size = 1024;

        while(sampleRate / size > RESOLUTION_HZ && size < 65536)
        {
            size *= 2;
        }

        mSize = size;
        mFFT = ComplexFFTFactory.getComplexFFT(size);
        mWindow = WindowFactory.getWindow(WindowType.BLACKMAN_HARRIS_4, size);
        mFrameI = new float[size];
        mFrameQ = new float[size];
        mSpectrum = new double[size];
    }

    /**
     * Indicates if the survey has enough frames
     */
    public boolean isComplete()
    {
        return mFrames >= FRAMES;
    }

    /**
     * Processes wideband samples until the survey is complete.  Frames are taken from each buffer in turn, skipping
     * the rest of the buffer, so a few buffers spread across time are enough.
     */
    public void receive(ComplexSamples samples)
    {
        if(isComplete())
        {
            return;
        }

        float[] i = samples.i();
        float[] q = samples.q();
        int offset = 0;

        while(offset < i.length && !isComplete())
        {
            int count = Math.min(i.length - offset, mSize - mFramePointer);
            System.arraycopy(i, offset, mFrameI, mFramePointer, count);
            System.arraycopy(q, offset, mFrameQ, mFramePointer, count);
            mFramePointer += count;
            offset += count;

            if(mFramePointer == mSize)
            {
                mFramePointer = 0;
                processFrame();

                //Two frames per buffer at most, for frames spread across time
                if(offset + mSize * 4 < i.length)
                {
                    offset += mSize * 4;
                }
            }
        }
    }

    private void processFrame()
    {
        for(int x = 0; x < mSize; x++)
        {
            mFrameI[x] *= mWindow[x];
            mFrameQ[x] *= mWindow[x];
        }

        mFFT.forward(mFrameI, mFrameQ);
        int half = mSize / 2;

        for(int x = 0; x < mSize; x++)
        {
            //Shift so that bin 0 is the lowest frequency
            int source = (x + half) % mSize;
            mSpectrum[x] += (double)mFrameI[source] * mFrameI[source] + (double)mFrameQ[source] * mFrameQ[source];
        }

        mFrames++;
    }

    /**
     * Measures the signal around the analyzed frequency, or null when the survey isn't complete
     */
    public Result measure()
    {
        return measure(mTargetOffset);
    }

    /** Measure another offset from the same completed spectrum. */
    public synchronized Result measure(double targetOffset)
    {
        if(!isComplete())
        {
            return null;
        }

        double binHz = mSampleRate / mSize;
        int size = mSize;

        //Leave out the band edges, where the tuner's filter rolls off
        int edge = size / 20;
        if(mSmoothed == null)
        {
            double[] db = new double[size];

            for(int x = 0; x < size; x++)
            {
                db[x] = 10.0 * Math.log10(Math.max(mSpectrum[x] / mFrames, 1E-30));
            }

            mSmoothed = smooth(db, Math.max(1, (int)Math.round(SMOOTHING_HZ / binHz / 2)));
            mFloor = floor(mSmoothed, edge, size - edge);
        }

        double[] smoothed = mSmoothed;
        double floor = mFloor;
        int target = (int)Math.round(targetOffset / binHz) + size / 2;

        if(target < edge || target >= size - edge || smoothed[target] < floor + SIGNAL_DB)
        {
            return new Result(0.0, 0.0, 0.0, Double.NaN, null);
        }

        int gap = (int)Math.round(GAP_HZ / binHz);
        int low = grow(smoothed, target, -1, floor + SIGNAL_DB, gap, edge);
        int high = grow(smoothed, target, 1, floor + SIGNAL_DB, gap, edge);
        double width = (high - low + 1) * binHz;
        double lowOffset = (low - size / 2) * binHz;
        double highOffset = (high + 1 - size / 2) * binHz;

        //Flatness: spread (dB) of the smoothed spectrum across the middle 80% of the region
        int span = high - low + 1;
        int from = low + span / 10;
        int to = high - span / 10;
        double flatness = Double.NaN;

        if(to - from > 4)
        {
            double sum = 0.0;
            double squares = 0.0;

            for(int x = from; x <= to; x++)
            {
                sum += smoothed[x];
                squares += smoothed[x] * smoothed[x];
            }

            int count = to - from + 1;
            double mean = sum / count;
            flatness = Math.sqrt(Math.max(0.0, squares / count - mean * mean));
        }

        boolean bandLimited = low <= edge || high >= size - edge - 1;
        return new Result(width, lowOffset, highOffset, flatness, classify(width, flatness, bandLimited));
    }

    /**
     * Likely kind of a wideband signal from its width and flatness
     */
    private static String classify(double width, double flatness, boolean bandLimited)
    {
        if(width < WIDEBAND_HZ)
        {
            return null;
        }

        String size = MHZ_FORMAT.format(width / 1E6) + " MHz wide";

        if(bandLimited)
        {
            return size + " or wider: fills the tuner bandwidth";
        }

        if(Double.isNaN(flatness) || flatness > 4.0)
        {
            return size + ", uneven: several signals or a wideband signal";
        }

        String kind = null;
        double mhz = width / 1E6;

        if(near(mhz, 1.08, 0.12))
        {
            kind = "LTE 1.4 MHz";
        }
        else if(near(mhz, 1.54, 0.1))
        {
            kind = "DAB";
        }
        else if(near(mhz, 2.7, 0.2))
        {
            kind = "LTE 3 MHz";
        }
        else if(near(mhz, 4.5, 0.3))
        {
            kind = "LTE 5 MHz";
        }
        else if(near(mhz, 5.38, 0.25))
        {
            kind = "ATSC digital TV";
        }
        else if(near(mhz, 5.7, 0.2) || near(mhz, 7.6, 0.25))
        {
            kind = "DVB-T digital TV";
        }
        else if(near(mhz, 9.0, 0.4))
        {
            kind = "LTE 10 MHz";
        }

        return size + ", flat: " + (kind != null ? "likely " + kind : "OFDM or spread spectrum");
    }

    private static boolean near(double value, double target, double tolerance)
    {
        return Math.abs(value - target) <= tolerance;
    }

    /**
     * Grows the region from the bin in the direction while the spectrum stays above the threshold, across gaps
     */
    private static int grow(double[] spectrum, int start, int direction, double threshold, int gap, int edge)
    {
        int last = start;
        int below = 0;

        for(int x = start; x >= edge && x < spectrum.length - edge; x += direction)
        {
            if(spectrum[x] >= threshold)
            {
                last = x;
                below = 0;
            }
            else if(++below > gap)
            {
                break;
            }
        }

        return last;
    }

    /**
     * Moving average of the values over +/- the half width
     */
    private static double[] smooth(double[] values, int halfWidth)
    {
        double[] smoothed = new double[values.length];

        for(int x = 0; x < values.length; x++)
        {
            double sum = 0.0;
            int count = 0;

            for(int y = Math.max(0, x - halfWidth); y <= Math.min(values.length - 1, x + halfWidth); y++)
            {
                sum += values[y];
                count++;
            }

            smoothed[x] = sum / count;
        }

        return smoothed;
    }

    /**
     * Noise floor: the lowest level that a tenth of the values cluster at, in 1 dB bins.  The most common level isn't
     * the floor when a wideband signal fills half of the spectrum; dips, e.g. a DC notch, are too few to count.
     */
    private static double floor(double[] values, int from, int to)
    {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;

        for(int x = from; x < to; x++)
        {
            min = Math.min(min, values[x]);
            max = Math.max(max, values[x]);
        }

        int bins = Math.max(1, (int)Math.ceil(max - min) + 1);
        int[] histogram = new int[bins];

        for(int x = from; x < to; x++)
        {
            histogram[(int)(values[x] - min)]++;
        }

        int total = to - from;
        int best = 0;
        int bestCount = -1;

        for(int x = 0; x < bins; x++)
        {
            int count = histogram[x] + (x > 0 ? histogram[x - 1] : 0) + (x < bins - 1 ? histogram[x + 1] : 0);

            if(count > bestCount)
            {
                best = x;
                bestCount = count;
            }

            //The first cluster of a tenth of the values, at its peak
            if(bestCount >= total / 10 && count < bestCount)
            {
                break;
            }
        }

        return min + best + 0.5;
    }

    /**
     * Survey result
     * @param width in Hertz of the contiguous signal around the analyzed frequency, or 0 when the frequency is at the
     * floor
     * @param lowOffset of the signal's lower edge from the analyzed frequency's offset base, in Hertz
     * @param highOffset of the signal's upper edge
     * @param flatness spread in dB of the signal's spectrum across its middle, or NaN
     * @param description of a wideband signal, or null when the signal isn't wideband
     */
    public record Result(double width, double lowOffset, double highOffset, double flatness, String description)
    {
        /**
         * Indicates if the analyzed frequency is in a wideband signal
         */
        public boolean isWideband()
        {
            return description != null;
        }
    }
}
