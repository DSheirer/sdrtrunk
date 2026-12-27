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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tracks when the signal is on the air, from its power in 0.5 ms pieces over the whole analysis, to describe its
 * activity and to find TDMA bursts.
 *
 * A piece is on when its power is above the midpoint (in dB) between the signal's level and the noise floor.  The
 * signal's level is a high percentile of the piece powers, and the floor is that level less the measured SNR, or a low
 * percentile of the powers when no signal was found.  When the powers don't span enough range to have both an on and
 * an off state, the signal is either always on (a signal was found) or never on.
 *
 * <ul>
 * <li>Activity: transmissions are runs of on pieces, joined across gaps shorter than 150 ms (TDMA bursts and fades
 * stay one transmission).  A signal on more than 95% of the time is continuous, like a control channel.</li>
 * <li>TDMA: bursts are on runs of 5 - 45 ms between off gaps of at least 3 ms.  Regular bursts, with most of the
 * intervals between burst starts at the same period, are TDMA: e.g. a DMR or P25 Phase 2 radio transmitting every 60
 * ms, or a TETRA radio every 56.7 ms.</li>
 * </ul>
 */
public class BurstTracker
{
    private static final double PIECE_SECONDS = 0.0005;
    private static final double JOIN_GAP_SECONDS = 0.15;
    private static final double MIN_BURST_SECONDS = 0.005;
    private static final double MAX_BURST_SECONDS = 0.045;
    private static final double MIN_BURST_GAP_SECONDS = 0.003;
    private static final double CONTINUOUS_SHARE = 0.95;
    private static final double ON_ABOVE_FLOOR = 2.5;
    /**
     * Pieces averaged for the on the air decision: 10 ms
     */
    private static final int ACTIVITY_PIECES = 20;
    /**
     * Least range in dB between the signal level and the floor to tell on from off
     */
    private static final double MIN_RANGE_DB = 6.0;

    private final double mSampleRate;
    private final int mPieceSize;
    private final double mSnr;
    private final boolean mSignalFound;
    private double mPieceSum;
    private int mPieceCount;
    private float[] mPowers = new float[4096];
    private int mPowerCount;

    /**
     * Constructs an instance
     * @param sampleRate of the samples
     * @param snr of the signal in dB, or NaN when no signal was found
     */
    public BurstTracker(double sampleRate, double snr)
    {
        mSampleRate = sampleRate;
        mPieceSize = Math.max(8, (int)Math.round(sampleRate * PIECE_SECONDS));
        mSnr = snr;
        mSignalFound = !Double.isNaN(snr);
    }

    /**
     * Processes filtered samples
     */
    public void process(float[] i, float[] q, int length)
    {
        for(int x = 0; x < length; x++)
        {
            mPieceSum += i[x] * i[x] + q[x] * q[x];

            if(++mPieceCount == mPieceSize)
            {
                if(mPowerCount == mPowers.length)
                {
                    mPowers = Arrays.copyOf(mPowers, mPowers.length * 2);
                }

                mPowers[mPowerCount++] = (float)(mPieceSum / mPieceSize);
                mPieceSum = 0.0;
                mPieceCount = 0;
            }
        }
    }

    /**
     * Seconds of samples tracked
     */
    public double getSeconds()
    {
        return mPowerCount * mPieceSize / mSampleRate;
    }

    /**
     * Measures the activity and bursts of the tracked signal
     * @param present indicates if the signal is present (e.g. bauded) when no signal was found above the floor: a
     * signal that fills the channel's passband has no floor to compare to
     */
    public Activity measure(boolean present)
    {
        int count = mPowerCount;

        //At least a second
        if(count * mPieceSize < mSampleRate)
        {
            return Activity.NONE;
        }

        float[] sorted = Arrays.copyOf(mPowers, count);
        Arrays.sort(sorted);
        double level = Math.max(sorted[(int)(count * 0.95)], 1E-20);
        double low = Math.max(sorted[(int)(count * 0.05)], 1E-20);
        double floor = mSignalFound ? level / Math.pow(10.0, Math.max(mSnr, 0.0) / 10.0) : low;
        double rangeDb = 10.0 * Math.log10(level / Math.max(floor, 1E-20));
        boolean[] on = new boolean[count];
        boolean[] burstOn = new boolean[count];

        if(rangeDb < MIN_RANGE_DB || 10.0 * Math.log10(level / low) < MIN_RANGE_DB / 2.0)
        {
            //Never off, or never on
            Arrays.fill(on, mSignalFound || present);
            Arrays.fill(burstOn, mSignalFound || present);
        }
        else
        {
            //4 dB above the floor, so that fades of the signal stay on, and at least 3 dB below the signal's level
            double threshold = Math.min(floor * ON_ABOVE_FLOOR, level * 0.5);

            //Bursts: halfway (dB) between the floor and the level, so that a weaker radio in the other TDMA slots, e.g.
            //DMR direct mode, is off
            double burstThreshold = Math.sqrt(level * floor);

            //On the air from the power averaged over 10 ms, so that short fades don't count as off; bursts from each piece
            int window = ACTIVITY_PIECES;
            double running = 0.0;

            for(int x = 0; x < count; x++)
            {
                running += mPowers[x];

                if(x >= window)
                {
                    running -= mPowers[x - window];
                }

                int length = Math.min(x + 1, window);
                on[Math.max(0, x - length / 2)] = running / length >= threshold;
                burstOn[x] = mPowers[x] >= burstThreshold;
            }

            //The last half window, from the last average
            for(int x = Math.max(0, count - window / 2); x < count; x++)
            {
                on[x] = running / Math.min(count, window) >= threshold;
            }
        }

        double pieceSeconds = mPieceSize / mSampleRate;
        int onCount = 0;

        for(boolean value: on)
        {
            if(value)
            {
                onCount++;
            }
        }

        //Transmissions: on runs joined across short gaps
        int joinGap = (int)Math.round(JOIN_GAP_SECONDS / pieceSeconds);
        List<double[]> transmissions = new ArrayList<>();
        int start = -1;
        int lastOn = -1;

        for(int x = 0; x < count; x++)
        {
            if(on[x])
            {
                if(start < 0 || x - lastOn > joinGap)
                {
                    if(start >= 0)
                    {
                        transmissions.add(new double[]{start * pieceSeconds, (lastOn + 1 - start) * pieceSeconds});
                    }

                    start = x;
                }

                lastOn = x;
            }
        }

        if(start >= 0)
        {
            transmissions.add(new double[]{start * pieceSeconds, (lastOn + 1 - start) * pieceSeconds});
        }

        //Bursts: short on runs between off gaps
        int minBurst = (int)Math.round(MIN_BURST_SECONDS / pieceSeconds);
        int maxBurst = (int)Math.round(MAX_BURST_SECONDS / pieceSeconds);
        int minGap = Math.max(2, (int)Math.round(MIN_BURST_GAP_SECONDS / pieceSeconds));
        List<Integer> burstStarts = new ArrayList<>();
        List<Integer> burstLengths = new ArrayList<>();
        int run = 0;
        int gap = 0;
        int runStart = 0;

        for(int x = 0; x <= count; x++)
        {
            boolean value = x < count && burstOn[x];

            if(value)
            {
                if(run == 0)
                {
                    runStart = x;
                    //Only a burst when it follows a real gap
                    if(gap < minGap && x > 0)
                    {
                        runStart = -1;
                    }
                }

                run++;
                gap = 0;
            }
            else
            {
                if(run > 0)
                {
                    //Ends at a real gap: look ahead
                    int end = x;
                    int ahead = 0;

                    while(end + ahead < count && !burstOn[end + ahead] && ahead < minGap)
                    {
                        ahead++;
                    }

                    if(runStart >= 0 && (ahead >= minGap || end + ahead >= count) && run >= minBurst &&
                        run <= maxBurst)
                    {
                        burstStarts.add(runStart);
                        burstLengths.add(run);
                    }
                }

                run = 0;
                gap++;
            }
        }

        Burst burst = findBurst(burstStarts, burstLengths, pieceSeconds);
        return new Activity((double)onCount / count, count * pieceSeconds, transmissions, burst);
    }

    /**
     * Finds the regular TDMA burst pattern: the most common interval between burst starts, and the share of the
     * intervals at it or at a multiple of it (a radio can skip frames)
     */
    private static Burst findBurst(List<Integer> starts, List<Integer> lengths, double pieceSeconds)
    {
        if(starts.size() < 6)
        {
            return null;
        }

        List<Double> intervals = new ArrayList<>();

        for(int x = 1; x < starts.size(); x++)
        {
            double interval = (starts.get(x) - starts.get(x - 1)) * pieceSeconds;

            if(interval <= 0.25)
            {
                intervals.add(interval);
            }
        }

        if(intervals.size() < 5)
        {
            return null;
        }

        //Most common interval in 1 ms bins, from 10 ms
        int[] histogram = new int[251];

        for(double interval: intervals)
        {
            histogram[(int)Math.round(interval * 1000.0)]++;
        }

        int bestBin = 10;
        int bestCount = 0;

        for(int x = 10; x < histogram.length - 1; x++)
        {
            int binCount = histogram[x - 1] + histogram[x] + histogram[x + 1];

            if(binCount > bestCount)
            {
                bestCount = binCount;
                bestBin = x;
            }
        }

        //Refine the period from the intervals near the best bin
        double sum = 0.0;
        int near = 0;

        for(double interval: intervals)
        {
            if(Math.abs(interval * 1000.0 - bestBin) <= 1.5)
            {
                sum += interval;
                near++;
            }
        }

        double period = near > 0 ? sum / near : bestBin / 1000.0;
        int regular = 0;

        for(double interval: intervals)
        {
            double multiple = Math.round(interval / period);

            if(multiple >= 1 && multiple <= 4 && Math.abs(interval - multiple * period) <= period * 0.08)
            {
                regular++;
            }
        }

        double[] burstLengths = lengths.stream().mapToDouble(length -> length * pieceSeconds).sorted().toArray();
        double medianLength = burstLengths[burstLengths.length / 2];
        return new Burst(period, medianLength, starts.size(), (double)regular / intervals.size());
    }

    /**
     * TDMA bursts
     * @param period in seconds between burst starts
     * @param length in seconds of the median burst
     * @param count of bursts
     * @param regularity share of the intervals between bursts at the period or a multiple of it
     */
    public record Burst(double period, double length, int count, double regularity)
    {
    }

    /**
     * Activity of the signal
     * @param onShare of the time the signal is on
     * @param seconds tracked
     * @param transmissions start and length in seconds of each transmission
     * @param burst TDMA bursts, or null
     */
    public record Activity(double onShare, double seconds, List<double[]> transmissions, Burst burst)
    {
        public static final Activity NONE = new Activity(0.0, 0.0, List.of(), null);

        /**
         * Indicates if the signal was on nearly all the time
         */
        public boolean isContinuous()
        {
            return seconds > 0 && onShare >= CONTINUOUS_SHARE;
        }

        /**
         * Mean length in seconds of the transmissions
         */
        public double meanTransmission()
        {
            return transmissions.isEmpty() ? 0.0 :
                transmissions.stream().mapToDouble(transmission -> transmission[1]).average().orElse(0.0);
        }
    }
}
