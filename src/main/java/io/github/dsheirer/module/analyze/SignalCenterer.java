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
import java.util.Arrays;

/**
 * Finds the signal in the channel from its spectrum: its center frequency offset, occupied bandwidth and SNR.
 *
 * The centerer averages short runs of FFT frames and keeps the maximum of each bin across the runs (max-hold), so that
 * a signal that transmits intermittently, e.g. a conventional repeater, shows as strongly as a continuous one.  The
 * noise floor is the most common level (mode) of the max-hold spectrum across the usable bandwidth: the channel's
 * noise plateau, rather than the attenuated band edges of a channel filter that's narrower than the usable bandwidth.  The signal is the region
 * around the strongest bin that stays above the threshold, which is 3 dB above the floor, or 20 dB below the peak for
 * a strong signal so that its skirts and an uneven floor don't widen it.  The signal center is the middle of the region's edges, which
 * is more robust than the power centroid for FSK signals whose symbols aren't equally likely.
 *
 * A signal that fills the channel filter, e.g. TETRA in a 25 kHz channel, has no noise plateau beside it, so its own
 * level is the floor and no signal stands out.  The measurement then reports the passband: the width around the center
 * that stays within 3 dB of the floor, which is the signal's width when the signal fills it.
 */
public class SignalCenterer
{
    /**
     * Frames averaged in each run before the run updates the max-hold spectrum
     */
    private static final int FRAMES_PER_RUN = 8;
    /**
     * Width in dB of the level histogram bins used to find the noise floor
     */
    private static final double FLOOR_HISTOGRAM_DB = 1.0;
    /**
     * Peak to floor ratio (6 dB) above which the channel has a signal.  The smoothed max-hold spectrum of noise varies
     * by about a dB, so this is well clear of noise.
     */
    private static final double SIGNAL_DETECT_RATIO = 4.0;
    /**
     * Ratio of the region threshold to the floor (3 dB)
     */
    private static final double REGION_FLOOR_RATIO = 2.0;
    /**
     * Ratio of the passband threshold to the floor (-3 dB)
     */
    private static final double PASSBAND_FLOOR_RATIO = 0.5;
    /**
     * Ratio of the region threshold to the peak (-20 dB), the occupied bandwidth of a strong signal, which keeps the
     * region from following an uneven noise floor or a neighbor's skirt
     */
    private static final double REGION_PEAK_RATIO = 0.01;
    /**
     * Gap in Hertz below the threshold that the region bridges, e.g. between FSK lobes
     */
    private static final double REGION_GAP_HZ = 400.0;
    /**
     * Region width in Hertz below which the region may be one line of a line spectrum
     */
    private static final double LINE_REGION_HZ = 3000.0;
    /**
     * Gap in Hertz between the lines of a line spectrum that the region bridges: tones up to 3 kHz
     */
    private static final double LINE_GAP_HZ = 3200.0;
    /**
     * Widest line spectrum in Hertz: a narrowband FM channel
     */
    private static final double LINE_SPECTRUM_MAX_HZ = 16000.0;
    /**
     * Noise shelf beside a wide signal: at least this far in dB below the most common level, at least this wide in
     * Hertz and this share of the most common level's bins, and at least this far in dB above the channel's edges,
     * which are the outer share of the usable bins on each side.
     */
    private static final double SHELF_BELOW_MODE_DB = 6.0;
    private static final double SHELF_MINIMUM_HZ = 1000.0;
    private static final double SHELF_SHARE = 0.15;
    private static final double SHELF_ABOVE_EDGE_DB = 3.0;
    private static final double SHELF_EDGE_SHARE = 0.025;
    /**
     * Smoothing width in Hertz of the max-hold spectrum
     */
    private static final double SMOOTHING_HZ = 250.0;

    private final double mSampleRate;
    private final int mSize;
    private final double mBinHz;
    private final int mUsableLow;
    private final int mUsableHigh;
    /**
     * Bins where the signal is searched for: the usable bandwidth, or less of it beside a neighboring signal
     */
    private final int mSearchLow;
    private final int mSearchHigh;
    private final ComplexFFT mFFT;
    private final float[] mWindow;
    private final float[] mFrameI;
    private final float[] mFrameQ;
    private final double[] mRun;
    private final double[] mMaxHold;
    private int mFramePointer;
    private int mRunFrames;
    private int mRuns;

    /**
     * Constructs an instance
     * @param sampleRate of the channel
     * @param usableBandwidth of the channel in Hertz, centered, where the channel filter passes the signal
     */
    public SignalCenterer(double sampleRate, double usableBandwidth)
    {
        this(sampleRate, usableBandwidth, 0.0);
    }

    /**
     * Constructs an instance
     * @param sampleRate of the channel
     * @param usableBandwidth of the channel in Hertz, centered, where the channel filter passes the signal
     * @param searchLimit most distance in Hertz from the channel center to search for the signal, so that a stronger
     * neighboring signal in the channel isn't measured instead, or 0 to search the usable bandwidth
     */
    public SignalCenterer(double sampleRate, double usableBandwidth, double searchLimit)
    {
        mSampleRate = sampleRate;
        int size = 256;

        //About 25 Hz resolution, e.g. 2048 bins at 50 kHz
        while(size * 2 <= sampleRate / 20.0)
        {
            size *= 2;
        }

        mSize = size;
        mBinHz = sampleRate / size;
        int halfUsable = (int)Math.min(size / 2 - 1, Math.floor(usableBandwidth / 2.0 / mBinHz));
        mUsableLow = size / 2 - halfUsable;
        mUsableHigh = size / 2 + halfUsable;
        int halfSearch = searchLimit > 0 ? (int)Math.min(halfUsable, Math.max(1, Math.floor(searchLimit / mBinHz))) :
            halfUsable;
        mSearchLow = size / 2 - halfSearch;
        mSearchHigh = size / 2 + halfSearch;
        mFFT = ComplexFFTFactory.getComplexFFT(size);
        mWindow = WindowFactory.getWindow(WindowType.BLACKMAN_HARRIS_4, size);
        mFrameI = new float[size];
        mFrameQ = new float[size];
        mRun = new double[size];
        mMaxHold = new double[size];
    }

    /**
     * Sample rate of the channel
     */
    public double getSampleRate()
    {
        return mSampleRate;
    }

    /**
     * Clears the measurements
     */
    public void reset()
    {
        mFramePointer = 0;
        mRunFrames = 0;
        mRuns = 0;
        Arrays.fill(mRun, 0.0);
        Arrays.fill(mMaxHold, 0.0);
    }

    /**
     * Number of completed max-hold runs
     */
    public int getRuns()
    {
        return mRuns;
    }

    /**
     * Adds samples to the measurement
     */
    public void receive(ComplexSamples samples)
    {
        float[] i = samples.i();
        float[] q = samples.q();

        for(int x = 0; x < i.length; x++)
        {
            mFrameI[mFramePointer] = i[x] * mWindow[mFramePointer];
            mFrameQ[mFramePointer] = q[x] * mWindow[mFramePointer];
            mFramePointer++;

            if(mFramePointer == mSize)
            {
                mFramePointer = 0;
                processFrame();
            }
        }
    }

    private void processFrame()
    {
        mFFT.forward(mFrameI, mFrameQ);
        int half = mSize / 2;

        //Shift so that bin 0 is the lowest (most negative) frequency and bin size/2 is DC
        for(int x = 0; x < mSize; x++)
        {
            int source = (x + half) % mSize;
            mRun[x] += (double)mFrameI[source] * mFrameI[source] + (double)mFrameQ[source] * mFrameQ[source];
        }

        mRunFrames++;

        if(mRunFrames == FRAMES_PER_RUN)
        {
            for(int x = 0; x < mSize; x++)
            {
                double power = mRun[x] / FRAMES_PER_RUN;

                if(power > mMaxHold[x])
                {
                    mMaxHold[x] = power;
                }
            }

            Arrays.fill(mRun, 0.0);
            mRunFrames = 0;
            mRuns++;
        }
    }

    /**
     * Measures the signal from the spectrum accumulated so far
     */
    public Measurement measure()
    {
        if(mRuns == 0)
        {
            return Measurement.NONE;
        }

        double[] smoothed = smooth(mMaxHold, Math.max(1, (int)Math.round(SMOOTHING_HZ / mBinHz)));
        double floor = getFloor(smoothed);

        if(floor <= 0)
        {
            return Measurement.NONE;
        }

        int peakBin = mSearchLow;

        for(int x = mSearchLow; x <= mSearchHigh; x++)
        {
            if(smoothed[x] > smoothed[peakBin])
            {
                peakBin = x;
            }
        }

        double peak = smoothed[peakBin];

        int gap = (int)Math.round(REGION_GAP_HZ / mBinHz);
        int passbandLow = findEdge(smoothed, mSize / 2, -1, floor * PASSBAND_FLOOR_RATIO, gap,
            mUsableLow, mUsableHigh);
        int passbandHigh = findEdge(smoothed, mSize / 2, 1, floor * PASSBAND_FLOOR_RATIO, gap,
            mUsableLow, mUsableHigh);
        double passband = (passbandHigh - passbandLow + 1) * mBinHz;

        //A peak at the end of a limited search is the skirt of the neighboring signal
        boolean skirt = mSearchLow > mUsableLow && (peakBin == mSearchLow || peakBin == mSearchHigh);

        if(skirt || peak < floor * SIGNAL_DETECT_RATIO)
        {
            return new Measurement(false, 0.0, 0.0, 10.0 * Math.log10(peak / floor), passband);
        }

        double threshold = Math.max(floor * REGION_FLOOR_RATIO, peak * REGION_PEAK_RATIO);
        int low = findEdge(smoothed, peakBin, -1, threshold, gap, mSearchLow, mSearchHigh);
        int high = findEdge(smoothed, peakBin, 1, threshold, gap, mSearchLow, mSearchHigh);

        //A narrow region can be one line of a line spectrum, e.g. FM with a single tone (paging tones), whose lines are
        //the tone frequency apart.  Bridge the lines, so that the center is the carrier between the outer lines.
        if((high - low + 1) * mBinHz < LINE_REGION_HZ)
        {
            int lineGap = (int)Math.round(LINE_GAP_HZ / mBinHz);
            int lineLow = findEdge(smoothed, peakBin, -1, threshold, lineGap, mSearchLow, mSearchHigh);
            int lineHigh = findEdge(smoothed, peakBin, 1, threshold, lineGap, mSearchLow, mSearchHigh);

            if((lineHigh - lineLow + 1) * mBinHz <= LINE_SPECTRUM_MAX_HZ)
            {
                low = lineLow;
                high = lineHigh;
            }
        }

        //Signal to noise ratio: the region's power above the floor against the floor's power across the region
        double signal = 0.0;

        for(int x = low; x <= high; x++)
        {
            signal += Math.max(0.0, smoothed[x] - floor);
        }

        double noise = floor * (high - low + 1);
        double snr = 10.0 * Math.log10(Math.max(signal, noise * 1E-3) / noise);
        double center = ((low + high) / 2.0 - mSize / 2.0) * mBinHz;
        double bandwidth = (high - low + 1) * mBinHz;
        return new Measurement(true, center, bandwidth, snr, passband);
    }

    /**
     * Noise floor: the mean of the bins near the most common level of the smoothed spectrum in the usable bandwidth.
     * The level histogram is smoothed across 3 dB so that the noise plateau's spread forms one peak.
     */
    private double getFloor(double[] smoothed)
    {
        double minimum = Double.MAX_VALUE;
        double maximum = -Double.MAX_VALUE;
        double[] levels = new double[mUsableHigh - mUsableLow + 1];

        for(int x = 0; x < levels.length; x++)
        {
            levels[x] = 10.0 * Math.log10(Math.max(smoothed[x + mUsableLow], 1E-30));
            minimum = Math.min(minimum, levels[x]);
            maximum = Math.max(maximum, levels[x]);
        }

        int bins = (int)Math.ceil((maximum - minimum) / FLOOR_HISTOGRAM_DB) + 1;
        int[] histogram = new int[bins];

        for(double level: levels)
        {
            histogram[(int)((level - minimum) / FLOOR_HISTOGRAM_DB)]++;
        }

        int mode = 0;
        int modeCount = -1;

        for(int x = 0; x < bins; x++)
        {
            int count = histogram[x] + (x > 0 ? histogram[x - 1] : 0) + (x < bins - 1 ? histogram[x + 1] : 0);

            if(count > modeCount)
            {
                mode = x;
                modeCount = count;
            }
        }

        mode = getNoiseShelf(levels, histogram, mode, modeCount, minimum);
        double modeLevel = minimum + (mode + 0.5) * FLOOR_HISTOGRAM_DB;
        double sum = 0.0;
        int count = 0;

        for(int x = 0; x < levels.length; x++)
        {
            if(Math.abs(levels[x] - modeLevel) <= 1.5 * FLOOR_HISTOGRAM_DB)
            {
                sum += smoothed[x + mUsableLow];
                count++;
            }
        }

        return count > 0 ? sum / count : 0.0;
    }

    /**
     * A wide signal, e.g. TETRA, that covers more of the usable bandwidth than the noise beside it makes its own level
     * the most common one, and a narrow carrier riding on it would be taken for the signal.  The noise beside it is
     * then a shelf of bins well below the most common level.  The channel filter's stopband is also a level well below
     * it, at the edges of the usable bandwidth, so a shelf is the noise only when the channel falls below it at an
     * edge.  One edge is enough: a neighbor's signal can raise the other.
     * @param levels of the usable bins in dB
     * @param histogram of the levels
     * @param mode bin of the histogram with the most common level
     * @param modeCount of the mode bin and its neighbors
     * @param minimum level of the histogram's first bin
     * @return histogram bin of the noise floor: the noise shelf, or the mode when there's none
     */
    private int getNoiseShelf(double[] levels, int[] histogram, int mode, int modeCount, double minimum)
    {
        int edgeBins = Math.max(1, (int)Math.round(levels.length * SHELF_EDGE_SHARE));
        double edgeLevel = Math.min(mean(levels, 0, edgeBins), mean(levels, levels.length - edgeBins,
            levels.length));
        int minimumBins = Math.max((int)Math.round(SHELF_MINIMUM_HZ / mBinHz), (int)(modeCount * SHELF_SHARE));
        int best = mode;
        int bestCount = 0;

        for(int x = 1; x <= mode - SHELF_BELOW_MODE_DB / FLOOR_HISTOGRAM_DB; x++)
        {
            int count = histogram[x] + histogram[x - 1] + (x < histogram.length - 1 ? histogram[x + 1] : 0);
            double level = minimum + (x + 0.5) * FLOOR_HISTOGRAM_DB;

            if(count >= minimumBins && count > bestCount && edgeLevel < level - SHELF_ABOVE_EDGE_DB)
            {
                best = x;
                bestCount = count;
            }
        }

        return best;
    }

    /**
     * Mean of the values in the range [start, end)
     */
    private static double mean(double[] values, int start, int end)
    {
        double sum = 0.0;

        for(int x = start; x < end; x++)
        {
            sum += values[x];
        }

        return end > start ? sum / (end - start) : 0.0;
    }

    /**
     * Finds the last bin above the threshold in the direction from the peak, bridging gaps up to the gap length.
     */
    private static int findEdge(double[] spectrum, int peak, int direction, double threshold, int gap, int low, int high)
    {
        int edge = peak;
        int below = 0;

        for(int x = peak + direction; x >= low && x <= high; x += direction)
        {
            if(spectrum[x] >= threshold)
            {
                edge = x;
                below = 0;
            }
            else if(++below > gap)
            {
                break;
            }
        }

        return edge;
    }

    /**
     * Moving average across the width
     */
    private static double[] smooth(double[] values, int width)
    {
        double[] smoothed = new double[values.length];
        int half = width / 2;

        for(int x = 0; x < values.length; x++)
        {
            int start = Math.max(0, x - half);
            int end = Math.min(values.length - 1, x + half);
            double sum = 0.0;

            for(int y = start; y <= end; y++)
            {
                sum += values[y];
            }

            smoothed[x] = sum / (end - start + 1);
        }

        return smoothed;
    }

    /**
     * Measurement of the signal in the channel
     * @param signalFound true when the channel has a signal
     * @param centerOffset of the signal in Hertz from the channel center
     * @param bandwidth occupied by the signal in Hertz
     * @param snr of the signal in dB, or of the strongest bin against the floor when there's no signal
     * @param passband width in Hertz around the channel center that's within 3 dB of the floor or above it
     */
    public record Measurement(boolean signalFound, double centerOffset, double bandwidth, double snr, double passband)
    {
        /**
         * Measurement before any spectrum has accumulated
         */
        public static final Measurement NONE = new Measurement(false, 0.0, 0.0, Double.NaN, 0.0);
    }
}
