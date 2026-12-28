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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.dsp.fft.ComplexFFT;
import io.github.dsheirer.dsp.fft.ComplexFFTFactory;
import io.github.dsheirer.dsp.window.WindowFactory;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Finds the active signals across a tuner's bandwidth while the tuner dwells on one frequency.
 *
 * The detector averages the power spectrum at about 1.2 kHz resolution over 100 ms periods.  Each period has its own
 * local noise floor: a low percentile of the spectrum in 100 kHz segments, smoothed across segments with a median so
 * that a segment full of signals doesn't raise the floor, and interpolated between segment centers so that it follows
 * the tuner's tilt across the band.  A bin is active in a period when it is a threshold above that floor.
 *
 * At the end of the dwell, adjacent bins that were ever active form regions, and regions split at spectral valleys so
 * that neighboring channels stay separate.  Each signal reports its center, occupied width (26 dB below its peak),
 * peak and mean signal to noise ratio, and duty cycle: the share of periods that the signal was active.
 *
 * A strong signal leaves weak artifacts nearby: its skirts, and receiver or transmitter spurs that key up with it.  A
 * signal far weaker than a nearby signal that it keys up with, active when the nearby signal is and for much of its
 * time, is dropped as such an artifact.  A short burst beside a strong continuous carrier, e.g. a control channel, is
 * active only while the carrier is, but for a small share of the carrier's time, so it's kept.
 *
 * Only a fixed number of frames per period are transformed, spread across the period, so the processing cost doesn't
 * grow with the sample rate.
 */
public class BandActivityDetector
{
    /**
     * Default level above the local noise floor for a bin to count as active
     */
    public static final double DEFAULT_THRESHOLD_DB = 6.0;
    private static final double RESOLUTION_HZ = 1250.0;
    private static final double PERIOD_SECONDS = 0.1;
    private static final int FRAMES_PER_PERIOD = 16;
    private static final double FLOOR_SEGMENT_HZ = 100000.0;
    private static final double FLOOR_PERCENTILE = 0.25;
    private static final int FLOOR_MEDIAN_SEGMENTS = 5;
    /**
     * Inactive gap that a signal's region bridges, e.g. the null at the center of a C4FM spectrum
     */
    private static final double BRIDGE_HZ = 2500.0;
    /**
     * Valley depth below both neighboring peaks that splits a region into two signals
     */
    private static final double SPLIT_DB = 6.0;
    /**
     * Peak height above the spectrum on each side for a signal beside known signals in a region, which the valley
     * split missed: well above the dB or so that the peak-hold spectrum of a signal's plateau varies
     */
    private static final double RESIDUAL_PROMINENCE_DB = 3.0;
    /**
     * Least active periods for a signal, so that an impulse doesn't count
     */
    private static final int MINIMUM_ACTIVE_PERIODS = 2;
    /**
     * Inactive periods within one transmission, e.g. a fade or the gap between a burst signal's slots
     */
    private static final int TRANSMISSION_GAP_PERIODS = 3;
    /**
     * Peak level above the activity threshold for a signal, so that marginal noise peaks don't count
     */
    private static final double MINIMUM_PEAK_MARGIN_DB = 3.0;
    /**
     * Level below the peak that bounds a signal's occupied width
     */
    private static final double OCCUPIED_DB = 26.0;
    /**
     * A signal this much weaker than a neighbor within ARTIFACT_RANGE_HZ, and keyed with it, is an artifact: active in
     * the neighbor's periods (ARTIFACT_OVERLAP of its own periods), and for much of the neighbor's time (ARTIFACT_KEYED of
     * the neighbor's periods).  A spur near the threshold that drops out now and then is still keyed with its source.
     */
    private static final double ARTIFACT_DB = 25.0;
    private static final double ARTIFACT_RANGE_HZ = 250000.0;
    private static final double ARTIFACT_OVERLAP = 0.9;
    private static final double ARTIFACT_KEYED = 0.5;

    private final double mSampleRate;
    private final long mCenterFrequency;
    private final double mThresholdDb;
    private final int mSize;
    private final double mBinHz;
    private final int mLowBin;
    private final int mHighBin;
    private final int mDcGuardBins;
    private final ComplexFFT mFFT;
    private final float[] mWindow;
    private final float[] mFrameI;
    private final float[] mFrameQ;
    private final double[] mPeriodPower;
    private final double[] mPeriodDb;
    private final double[] mFloor;
    private final int[] mActivePeriods;
    private final double[] mMaxSnr;
    private final double[] mSnrSum;
    private final BitSet[] mActivity;
    private final long mPeriodSamples;
    private final long mFrameStride;
    private int mFramePointer;
    private long mSamplesToSkip;
    private long mPeriodSampleCount;
    private int mPeriodFrames;
    private int mPeriods;
    private double mFloorSum;

    /**
     * Constructs an instance
     * @param sampleRate of the tuner samples
     * @param centerFrequency of the tuner samples in Hertz
     * @param usableBandwidth of the tuner in Hertz: signals outside it, where the tuner's filter rolls off, are ignored
     * @param dcGuardHz width at the center to ignore, for tuners with a DC spur, or 0
     * @param thresholdDb level above the local noise floor for activity
     */
    public BandActivityDetector(double sampleRate, long centerFrequency, double usableBandwidth, double dcGuardHz,
                                double thresholdDb)
    {
        mSampleRate = sampleRate;
        mCenterFrequency = centerFrequency;
        mThresholdDb = thresholdDb;

        int size = 1024;

        while(sampleRate / size > RESOLUTION_HZ && size < 65536)
        {
            size *= 2;
        }

        mSize = size;
        mBinHz = sampleRate / size;
        int usableBins = (int)Math.min(size, Math.floor(Math.min(usableBandwidth, sampleRate) / mBinHz));
        mLowBin = (size - usableBins) / 2;
        mHighBin = mLowBin + usableBins - 1;
        mDcGuardBins = dcGuardHz > 0 ? (int)Math.ceil(dcGuardHz / mBinHz / 2.0) : -1;
        mFFT = ComplexFFTFactory.getComplexFFT(size);
        mWindow = WindowFactory.getWindow(WindowType.BLACKMAN_HARRIS_4, size);
        mFrameI = new float[size];
        mFrameQ = new float[size];
        mPeriodPower = new double[size];
        mPeriodDb = new double[size];
        mFloor = new double[size];
        mActivePeriods = new int[size];
        mMaxSnr = new double[size];
        Arrays.fill(mMaxSnr, Double.NEGATIVE_INFINITY);
        mSnrSum = new double[size];
        mActivity = new BitSet[size];
        mPeriodSamples = Math.max(size, Math.round(sampleRate * PERIOD_SECONDS));
        mFrameStride = Math.max(size, mPeriodSamples / FRAMES_PER_PERIOD);
    }

    /**
     * Constructs an instance with the default threshold and no DC guard
     */
    public BandActivityDetector(double sampleRate, long centerFrequency, double usableBandwidth)
    {
        this(sampleRate, centerFrequency, usableBandwidth, 0, DEFAULT_THRESHOLD_DB);
    }

    /**
     * Center frequency of the samples
     */
    public long getCenterFrequency()
    {
        return mCenterFrequency;
    }

    /**
     * Time of samples processed, in milliseconds
     */
    public long getElapsedMillis()
    {
        return Math.round(mPeriods * PERIOD_SECONDS * 1000.0);
    }

    /**
     * Number of completed 100 ms periods
     */
    public int getPeriods()
    {
        return mPeriods;
    }

    /**
     * Mean noise floor across the usable band and periods, in dB full scale per bin, or NaN before the first period
     */
    public double getNoiseFloorDb()
    {
        return mPeriods > 0 ? mFloorSum / mPeriods : Double.NaN;
    }

    /**
     * Processes tuner samples
     */
    public void receive(ComplexSamples samples)
    {
        float[] i = samples.i();
        float[] q = samples.q();
        int offset = 0;
        int length = i.length;

        while(offset < length)
        {
            if(mSamplesToSkip > 0)
            {
                int skip = (int)Math.min(mSamplesToSkip, length - offset);
                offset += skip;
                mSamplesToSkip -= skip;
                countSamples(skip);
                continue;
            }

            int count = Math.min(length - offset, mSize - mFramePointer);
            System.arraycopy(i, offset, mFrameI, mFramePointer, count);
            System.arraycopy(q, offset, mFrameQ, mFramePointer, count);
            mFramePointer += count;
            offset += count;

            if(mFramePointer == mSize)
            {
                mFramePointer = 0;
                processFrame();
                mSamplesToSkip = mFrameStride - mSize;
            }

            countSamples(count);
        }
    }

    /**
     * Counts samples towards the period and completes the period at its end
     */
    private void countSamples(long count)
    {
        mPeriodSampleCount += count;

        if(mPeriodSampleCount >= mPeriodSamples)
        {
            mPeriodSampleCount -= mPeriodSamples;
            completePeriod();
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
            mPeriodPower[x] += (double)mFrameI[source] * mFrameI[source] + (double)mFrameQ[source] * mFrameQ[source];
        }

        mPeriodFrames++;
    }

    /**
     * Compares the period's average spectrum to its local floor and counts the active bins
     */
    private void completePeriod()
    {
        if(mPeriodFrames == 0)
        {
            return;
        }

        double scale = 1.0 / ((double)mPeriodFrames * mSize * mSize);

        for(int x = 0; x < mSize; x++)
        {
            mPeriodDb[x] = 10.0 * Math.log10(Math.max(mPeriodPower[x] * scale, 1E-30));
        }

        Arrays.fill(mPeriodPower, 0.0);
        mPeriodFrames = 0;
        updateFloor();

        double floorSum = 0.0;

        for(int x = mLowBin; x <= mHighBin; x++)
        {
            floorSum += mFloor[x];

            if(isGuarded(x))
            {
                continue;
            }

            double snr = mPeriodDb[x] - mFloor[x];

            if(snr > mMaxSnr[x])
            {
                mMaxSnr[x] = snr;
            }

            if(snr >= mThresholdDb)
            {
                mActivePeriods[x]++;
                mSnrSum[x] += snr;

                if(mActivity[x] == null)
                {
                    mActivity[x] = new BitSet();
                }

                mActivity[x].set(mPeriods);
            }
        }

        mFloorSum += floorSum / (mHighBin - mLowBin + 1);
        mPeriods++;
    }

    /**
     * Indicates if the bin is inside the DC guard
     */
    private boolean isGuarded(int bin)
    {
        return mDcGuardBins >= 0 && Math.abs(bin - mSize / 2) <= mDcGuardBins;
    }

    /**
     * Calculates the period's local noise floor for each usable bin
     */
    private void updateFloor()
    {
        int segmentBins = Math.max(16, (int)Math.round(FLOOR_SEGMENT_HZ / mBinHz));
        int usable = mHighBin - mLowBin + 1;
        int segments = Math.max(1, usable / segmentBins);
        double[] levels = new double[segments];
        double[] values = new double[segmentBins * 2];

        for(int s = 0; s < segments; s++)
        {
            int from = mLowBin + s * usable / segments;
            int to = mLowBin + (s + 1) * usable / segments;
            int count = 0;

            for(int x = from; x < to; x++)
            {
                if(!isGuarded(x))
                {
                    if(count == values.length)
                    {
                        values = Arrays.copyOf(values, values.length * 2);
                    }

                    values[count++] = mPeriodDb[x];
                }
            }

            if(count == 0)
            {
                levels[s] = Double.NaN;
                continue;
            }

            Arrays.sort(values, 0, count);
            levels[s] = values[(int)(count * FLOOR_PERCENTILE)];
        }

        //Median across neighboring segments, so a segment filled by a wideband signal takes its neighbors' floor
        double[] smoothed = new double[segments];
        int reach = FLOOR_MEDIAN_SEGMENTS / 2;

        for(int s = 0; s < segments; s++)
        {
            double[] window = new double[FLOOR_MEDIAN_SEGMENTS];
            int count = 0;

            for(int n = Math.max(0, s - reach); n <= Math.min(segments - 1, s + reach); n++)
            {
                if(!Double.isNaN(levels[n]))
                {
                    window[count++] = levels[n];
                }
            }

            if(count == 0)
            {
                smoothed[s] = Double.NaN;
            }
            else
            {
                Arrays.sort(window, 0, count);
                smoothed[s] = window[count / 2];
            }
        }

        //Fill gaps from a neighbor
        for(int s = 1; s < segments; s++)
        {
            if(Double.isNaN(smoothed[s]))
            {
                smoothed[s] = smoothed[s - 1];
            }
        }

        for(int s = segments - 2; s >= 0; s--)
        {
            if(Double.isNaN(smoothed[s]))
            {
                smoothed[s] = smoothed[s + 1];
            }
        }

        //Interpolate between segment centers
        for(int x = mLowBin; x <= mHighBin; x++)
        {
            double position = (double)(x - mLowBin) * segments / usable - 0.5;

            if(position <= 0)
            {
                mFloor[x] = smoothed[0];
            }
            else if(position >= segments - 1)
            {
                mFloor[x] = smoothed[segments - 1];
            }
            else
            {
                int index = (int)position;
                double fraction = position - index;
                mFloor[x] = smoothed[index] + (smoothed[index + 1] - smoothed[index]) * fraction;
            }
        }
    }

    /**
     * Signals detected so far, lowest frequency first
     */
    public List<DetectedSignal> getSignals()
    {
        List<Measured> measured = new ArrayList<>();
        List<DetectedSignal> signals = new ArrayList<>();

        if(mPeriods == 0)
        {
            return signals;
        }

        int bridge = (int)Math.round(BRIDGE_HZ / mBinHz);
        int x = mLowBin;

        while(x <= mHighBin)
        {
            if(mActivePeriods[x] == 0)
            {
                x++;
                continue;
            }

            int start = x;
            int end = x;
            int gap = 0;
            x++;

            while(x <= mHighBin)
            {
                if(mActivePeriods[x] > 0)
                {
                    end = x;
                    gap = 0;
                }
                else if(++gap > bridge)
                {
                    break;
                }

                x++;
            }

            for(int[] part: split(start, end))
            {
                Measured signal = measure(part[0], part[1]);

                if(signal != null)
                {
                    measured.add(signal);
                }
            }
        }

        for(Measured signal: measured)
        {
            if(!isArtifact(signal, measured))
            {
                signals.add(signal.signal());
            }
        }

        return signals;
    }

    /**
     * Signals beside the known signals in a detected signal's region.  Signals on adjacent channels that touch, e.g. a
     * narrowband carrier between two TETRA carriers, can have no valley deep enough between them to split the region,
     * so the region reports one signal.  Once some of the signals in it are identified, the rest of the region is
     * searched for peaks that stand at least RESIDUAL_PROMINENCE_DB above the spectrum on each side: each is a signal
     * of its own.
     * @param signal reported by getSignals()
     * @param known ranges in Hertz, {low, high}, of the identified signals in the region
     * @return signals beside the known signals, or an empty list
     */
    public List<DetectedSignal> getResiduals(DetectedSignal signal, List<long[]> known)
    {
        List<DetectedSignal> residuals = new ArrayList<>();

        if(mPeriods == 0 || known.isEmpty())
        {
            return residuals;
        }

        int start = Math.max(mLowBin, toBin(signal.frequency() - signal.bandwidth() / 2.0));
        int end = Math.min(mHighBin, toBin(signal.frequency() + signal.bandwidth() / 2.0));
        int x = start;

        while(x <= end)
        {
            if(isKnown(x, known))
            {
                x++;
                continue;
            }

            int segmentStart = x;

            while(x <= end && !isKnown(x, known))
            {
                x++;
            }

            int segmentEnd = x - 1;
            int peakBin = getResidualPeak(segmentStart, segmentEnd);

            if(peakBin >= 0)
            {
                //The signal spans the peak's slopes down to the lowest bins on each side
                int low = peakBin;
                int high = peakBin;

                for(int y = peakBin - 1; y >= segmentStart; y--)
                {
                    if(value(y) < value(low))
                    {
                        low = y;
                    }
                }

                for(int y = peakBin + 1; y <= segmentEnd; y++)
                {
                    if(value(y) < value(high))
                    {
                        high = y;
                    }
                }

                Measured measured = measure(low, high);

                if(measured != null)
                {
                    residuals.add(measured.signal());
                }
            }
        }

        return residuals;
    }

    /**
     * Strongest bin of the segment that rises RESIDUAL_PROMINENCE_DB above the lowest bins on both sides of it within
     * the segment and clears the activity threshold, or -1.  A bin at the segment's edge doesn't count: it's the skirt
     * of the known signal beside it.
     */
    private int getResidualPeak(int start, int end)
    {
        int best = -1;

        for(int x = start + 1; x < end; x++)
        {
            double peak = value(x);

            if(peak < mThresholdDb + MINIMUM_PEAK_MARGIN_DB || (best >= 0 && peak <= value(best)))
            {
                continue;
            }

            double lowSide = Double.MAX_VALUE;
            double highSide = Double.MAX_VALUE;

            for(int y = start; y < x; y++)
            {
                lowSide = Math.min(lowSide, value(y));
            }

            for(int y = x + 1; y <= end; y++)
            {
                highSide = Math.min(highSide, value(y));
            }

            if(peak - lowSide >= RESIDUAL_PROMINENCE_DB && peak - highSide >= RESIDUAL_PROMINENCE_DB)
            {
                best = x;
            }
        }

        return best;
    }

    /**
     * Indicates if the bin is within one of the known signals' ranges
     */
    private boolean isKnown(int bin, List<long[]> known)
    {
        long frequency = mCenterFrequency + Math.round((bin - mSize / 2.0) * mBinHz);

        for(long[] range: known)
        {
            if(frequency >= range[0] && frequency <= range[1])
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Bin of a frequency
     */
    private int toBin(double frequency)
    {
        return (int)Math.round((frequency - mCenterFrequency) / mBinHz + mSize / 2.0);
    }

    /**
     * Indicates if the signal is an artifact of a much stronger nearby signal that is active in the same periods
     */
    private static boolean isArtifact(Measured signal, List<Measured> signals)
    {
        int active = signal.activity().cardinality();

        for(Measured other: signals)
        {
            if(other != signal &&
               other.signal().peakSnrDb() >= signal.signal().peakSnrDb() + ARTIFACT_DB &&
               Math.abs(other.signal().frequency() - signal.signal().frequency()) <= ARTIFACT_RANGE_HZ)
            {
                BitSet overlap = (BitSet)signal.activity().clone();
                overlap.and(other.activity());
                int shared = overlap.cardinality();

                //An artifact keys up with its source: it's on when the source is on, and on for much of the time
                //that the source is on.  A burst beside a continuous carrier, e.g. a control channel, is also only on
                //while the carrier is on, but for a small share of the carrier's time, so it isn't an artifact.
                if(shared >= active * ARTIFACT_OVERLAP && shared >= other.activity().cardinality() * ARTIFACT_KEYED)
                {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * A measured signal with the periods that it was active
     */
    private record Measured(DetectedSignal signal, BitSet activity)
    {
    }

    /**
     * Splits a region at valleys in its peak-hold spectrum that are at least SPLIT_DB below the peaks on each side
     * @return inclusive bin ranges
     */
    private List<int[]> split(int start, int end)
    {
        List<int[]> parts = new ArrayList<>();
        int partStart = start;
        double peak = value(start);
        double minimum = peak;
        int minimumBin = start;
        boolean falling = false;

        for(int x = start + 1; x <= end; x++)
        {
            double value = value(x);

            if(!falling)
            {
                if(value > peak)
                {
                    peak = value;
                }
                else if(value < peak - SPLIT_DB)
                {
                    falling = true;
                    minimum = value;
                    minimumBin = x;
                }
            }
            else if(value < minimum)
            {
                minimum = value;
                minimumBin = x;
            }
            else if(value > minimum + SPLIT_DB)
            {
                parts.add(new int[]{partStart, minimumBin - 1});
                partStart = minimumBin;
                peak = value;
                falling = false;
            }
        }

        parts.add(new int[]{partStart, end});
        return parts;
    }

    /**
     * Peak-hold signal to noise ratio of a bin, with bins that were never measured treated as noise
     */
    private double value(int bin)
    {
        return Double.isInfinite(mMaxSnr[bin]) ? 0.0 : mMaxSnr[bin];
    }

    /**
     * Measures the signal across the inclusive bin range, or returns null when it was too brief or too weak
     */
    private Measured measure(int start, int end)
    {
        double peakSnr = Double.NEGATIVE_INFINITY;
        int peakBin = start;

        for(int x = start; x <= end; x++)
        {
            if(value(x) > peakSnr)
            {
                peakSnr = value(x);
                peakBin = x;
            }
        }

        if(peakSnr < mThresholdDb + MINIMUM_PEAK_MARGIN_DB)
        {
            return null;
        }

        //Occupied width: the bins around the peak within OCCUPIED_DB of it, and above the threshold
        double edge = Math.max(mThresholdDb, peakSnr - OCCUPIED_DB);
        int low = peakBin;
        int high = peakBin;

        while(low > start && value(low - 1) >= edge)
        {
            low--;
        }

        while(high < end && value(high + 1) >= edge)
        {
            high++;
        }

        BitSet activity = new BitSet();
        double weightSum = 0.0;
        double weightedBin = 0.0;
        double snrSum = 0.0;
        int snrCount = 0;

        for(int x = low; x <= high; x++)
        {
            if(mActivity[x] != null)
            {
                activity.or(mActivity[x]);
            }

            snrSum += mSnrSum[x];
            snrCount += mActivePeriods[x];
            double weight = Math.pow(10.0, value(x) / 10.0);
            weightSum += weight;
            weightedBin += weight * x;
        }

        int activePeriods = activity.cardinality();

        if(activePeriods < MINIMUM_ACTIVE_PERIODS)
        {
            return null;
        }

        double centerBin = weightSum > 0 ? weightedBin / weightSum : peakBin;
        int lastActive = activity.previousSetBit(mPeriods - 1);
        long quietMillis = Math.round((mPeriods - 1 - lastActive) * PERIOD_SECONDS * 1000.0);
        int onset = lastActive;
        int previous = activity.previousSetBit(onset - 1);

        while(previous >= 0 && onset - previous <= TRANSMISSION_GAP_PERIODS + 1)
        {
            onset = previous;
            previous = activity.previousSetBit(onset - 1);
        }

        long onsetMillis = Math.round((mPeriods - onset) * PERIOD_SECONDS * 1000.0);
        long frequency = mCenterFrequency + Math.round((centerBin - mSize / 2.0) * mBinHz);
        double bandwidth = (high - low + 1) * mBinHz;
        double meanSnr = snrCount > 0 ? snrSum / snrCount : Double.NaN;

        return new Measured(new DetectedSignal(frequency, bandwidth, peakSnr, meanSnr,
            (double)activePeriods / mPeriods, quietMillis, onsetMillis), activity);
    }

    /**
     * An active signal found by the detector
     * @param frequency center frequency in Hertz
     * @param bandwidth occupied width in Hertz: the bins above the threshold
     * @param peakSnrDb highest 100 ms average level above the noise floor, per bin
     * @param meanSnrDb mean level above the noise floor while active, per bin
     * @param dutyCycle share of the dwell that the signal was active, 0.0 to 1.0
     * @param quietMillis time since the signal was last active: 0 when it was active in the latest period
     * @param onsetMillis time since the start of the signal's latest transmission: the detector's elapsed time when the
     * transmission was on from the start
     */
    public record DetectedSignal(long frequency, double bandwidth, double peakSnrDb, double meanSnrDb,
                                 double dutyCycle, long quietMillis, long onsetMillis)
    {
        public DetectedSignal(long frequency, double bandwidth, double peakSnrDb, double meanSnrDb, double dutyCycle)
        {
            this(frequency, bandwidth, peakSnrDb, meanSnrDb, dutyCycle, 0, 0);
        }
    }
}
