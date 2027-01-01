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

package io.github.dsheirer.dsp.squelch;

import java.util.Arrays;

/**
 * Automatic transmission activity detector for splitting channel baseband (I/Q) recordings without a user threshold.
 *
 * Signal power is measured in 5 ms blocks scaled to the sample rate. Recording opens after 10 ms at or above 5 dB
 * over the learned noise floor and closes after a 500 ms hang below 2 dB over the noise floor, recording through the
 * entire hang period.
 *
 * The noise floor is a low percentile over roughly 10 seconds of block powers from intervals that classify as complex
 * gaussian noise using the E[P^2]/E[P]^2 ratio (about 2.0 for gaussian noise, lower for a carrier). Until real noise
 * has been measured, the detector records continuously so that a control channel or a transmission already in progress
 * at startup is never lost. There is no carrier timeout: upward floor movement is frozen while recording unless
 * sustained consecutive intervals classify as noise (such as after a tuner gain step on a noise-only channel).
 */
public class BasebandSquelchDetector
{
    private static final int DEFAULT_SAMPLE_RATE = 50000;
    private static final double BLOCK_SECONDS = 0.005;
    private static final int OPEN_BLOCKS = 2; //10 ms
    private static final int HANG_BLOCKS = 100; //500 ms
    private static final int NOISE_INTERVAL_BLOCKS = 100; //500 ms
    private static final int NOISE_HISTORY_BLOCKS = 2000; //10 seconds
    private static final int SUSTAINED_NOISE_INTERVALS = 5; //2.5 seconds
    private static final double NOISE_FLOOR_PERCENTILE = 0.20;
    private static final double NOISE_POWER_RATIO_MIN = 1.85;
    private static final double NOISE_POWER_RATIO_MAX = 2.25;
    private static final double OPEN_RATIO = Math.pow(10.0, 5.0 / 10.0); //+5 dB
    private static final double CLOSE_RATIO = Math.pow(10.0, 2.0 / 10.0); //+2 dB

    private int mBlockSize;
    private int mBlockSampleCount = 0;
    private double mBlockPower = 0.0;
    private double mBlockPowerSquared = 0.0;

    private final double[] mIntervalBlocks = new double[NOISE_INTERVAL_BLOCKS];
    private int mIntervalBlockCount = 0;
    private double mIntervalRatioSum = 0.0;

    private final double[] mNoiseHistory = new double[NOISE_HISTORY_BLOCKS];
    private int mNoiseHistoryPointer = 0;
    private int mNoiseHistoryCount = 0;

    private final double[] mRecoveryBlocks = new double[SUSTAINED_NOISE_INTERVALS * NOISE_INTERVAL_BLOCKS];
    private int mSustainedNoiseIntervals = 0;

    private boolean mHasNoiseFloor = false;
    private double mNoiseFloor = 0.0;
    private boolean mRecording = true;
    private int mOpenCount = 0;
    private int mHangCount = 0;

    /**
     * Constructs an instance at the default sample rate.
     */
    public BasebandSquelchDetector()
    {
        this(DEFAULT_SAMPLE_RATE);
    }

    /**
     * Constructs an instance sized for the specified sample rate.
     * @param sampleRate in hertz
     */
    public BasebandSquelchDetector(int sampleRate)
    {
        setSampleRate(sampleRate);
    }

    /**
     * Sets the sample rate to size the 5 ms power blocks.
     * @param sampleRate in hertz
     */
    public void setSampleRate(int sampleRate)
    {
        mBlockSize = Math.max(1, (int)Math.round(sampleRate * BLOCK_SECONDS));
        mBlockSampleCount = 0;
        mBlockPower = 0.0;
        mBlockPowerSquared = 0.0;
    }

    /**
     * Processes one complex I/Q sample.
     * @param inphase I sample
     * @param quadrature Q sample
     */
    public void process(float inphase, float quadrature)
    {
        process(inphase * inphase + quadrature * quadrature);
    }

    /**
     * Processes the instantaneous power (I^2 + Q^2) of one complex sample.
     * @param power instantaneous sample power
     */
    public void process(float power)
    {
        mBlockPower += power;
        mBlockPowerSquared += (double)power * power;
        mBlockSampleCount++;

        if(mBlockSampleCount >= mBlockSize)
        {
            double mean = mBlockPower / mBlockSampleCount;
            double ratio = mean > 0.0 ?
                ((mBlockPowerSquared / mBlockSampleCount) / (mean * mean)) *
                    ((double)(mBlockSampleCount + 1) / mBlockSampleCount) :
                0.0;
            mBlockPower = 0.0;
            mBlockPowerSquared = 0.0;
            mBlockSampleCount = 0;
            processBlock(mean, ratio);
        }
    }

    /**
     * Indicates whether samples should currently be recorded.
     */
    public boolean isRecording()
    {
        return mRecording;
    }

    /**
     * Indicates whether the detector has measured real noise and established a noise floor.
     */
    public boolean hasNoiseFloor()
    {
        return mHasNoiseFloor;
    }

    /**
     * Current noise floor estimate in dB, or NaN before real noise has been measured.
     */
    public float getNoiseFloorDb()
    {
        return mHasNoiseFloor ? (float)(10.0 * Math.log10(mNoiseFloor)) : Float.NaN;
    }

    private void processBlock(double power, double ratio)
    {
        mIntervalBlocks[mIntervalBlockCount] = power;
        mIntervalRatioSum += ratio;
        mIntervalBlockCount++;

        if(mHasNoiseFloor)
        {
            if(!mRecording)
            {
                mOpenCount = (power >= mNoiseFloor * OPEN_RATIO) ? mOpenCount + 1 : 0;

                if(mOpenCount >= OPEN_BLOCKS)
                {
                    mOpenCount = 0;
                    mHangCount = 0;
                    mSustainedNoiseIntervals = 0;
                    mRecording = true;
                }
            }
            else if(power >= mNoiseFloor * CLOSE_RATIO)
            {
                mHangCount = 0;
            }
            else
            {
                mHangCount++;

                if(mHangCount >= HANG_BLOCKS)
                {
                    mHangCount = 0;
                    mSustainedNoiseIntervals = 0;
                    mRecording = false;
                }
            }
        }

        if(mIntervalBlockCount >= NOISE_INTERVAL_BLOCKS)
        {
            processNoiseInterval();
            mIntervalBlockCount = 0;
            mIntervalRatioSum = 0.0;
        }
    }

    private void processNoiseInterval()
    {
        double meanRatio = mIntervalRatioSum / NOISE_INTERVAL_BLOCKS;
        boolean isNoise = meanRatio >= NOISE_POWER_RATIO_MIN && meanRatio <= NOISE_POWER_RATIO_MAX;

        if(!mHasNoiseFloor)
        {
            if(isNoise)
            {
                addNoiseBlocks(mIntervalBlocks, NOISE_INTERVAL_BLOCKS);
                mNoiseFloor = computeNoiseFloor();
                mHasNoiseFloor = true;
                mSustainedNoiseIntervals = 0;
                applyTrailingHang();
            }

            return;
        }

        if(!mRecording)
        {
            mSustainedNoiseIntervals = 0;

            if(isNoise)
            {
                addNoiseBlocks(mIntervalBlocks, NOISE_INTERVAL_BLOCKS);
                mNoiseFloor = computeNoiseFloor();
            }

            return;
        }

        //While recording, freeze upward floor movement unless sustained intervals classify as noise
        //(for example after a tuner gain increase on a noise-only channel).
        if(isNoise)
        {
            System.arraycopy(mIntervalBlocks, 0, mRecoveryBlocks,
                mSustainedNoiseIntervals * NOISE_INTERVAL_BLOCKS, NOISE_INTERVAL_BLOCKS);
            mSustainedNoiseIntervals++;

            if(mSustainedNoiseIntervals >= SUSTAINED_NOISE_INTERVALS)
            {
                replaceNoiseHistory(mRecoveryBlocks, mRecoveryBlocks.length);
                mNoiseFloor = computeNoiseFloor();
                mSustainedNoiseIntervals = 0;
                applyTrailingHang();
            }
        }
        else
        {
            mSustainedNoiseIntervals = 0;
        }
    }

    private void applyTrailingHang()
    {
        int trailingBelowClose = 0;
        double closeThreshold = mNoiseFloor * CLOSE_RATIO;

        for(int x = NOISE_INTERVAL_BLOCKS - 1; x >= 0; x--)
        {
            if(mIntervalBlocks[x] < closeThreshold)
            {
                trailingBelowClose++;
            }
            else
            {
                break;
            }
        }

        if(trailingBelowClose >= HANG_BLOCKS)
        {
            mHangCount = 0;
            mRecording = false;
        }
        else
        {
            mHangCount = trailingBelowClose;
        }
    }

    private void addNoiseBlocks(double[] blocks, int length)
    {
        for(int x = 0; x < length; x++)
        {
            mNoiseHistory[mNoiseHistoryPointer] = blocks[x];
            mNoiseHistoryPointer = (mNoiseHistoryPointer + 1) % NOISE_HISTORY_BLOCKS;
            mNoiseHistoryCount = Math.min(mNoiseHistoryCount + 1, NOISE_HISTORY_BLOCKS);
        }
    }

    private void replaceNoiseHistory(double[] blocks, int length)
    {
        mNoiseHistoryPointer = 0;
        mNoiseHistoryCount = 0;
        addNoiseBlocks(blocks, length);
    }

    private double computeNoiseFloor()
    {
        double[] sorted = Arrays.copyOf(mNoiseHistory, mNoiseHistoryCount);
        Arrays.sort(sorted);
        int index = (int)Math.floor((sorted.length - 1) * NOISE_FLOOR_PERCENTILE);
        return sorted[index];
    }
}
