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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.dsp.c4fm.C4FMSymbolProcessor;
import io.github.dsheirer.dsp.c4fm.ISoftC4FMSyncDetector;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.m17.sync.M17SoftSyncDetector;

/**
 * M17 symbol processor: 4800 symbols per second 4FSK (+/-2400 Hz outer deviation) with 8-symbol sync patterns.
 *
 * Until the message framer locks to a transmission, by decoding a valid frame, each sync detection is as likely to be
 * false as real.  So, each detection is applied as an initial acquisition, with its timing, balance and gain corrections
 * in full, otherwise a false detection would limit the corrections from the real sync that follows it.
 */
public class M17SymbolProcessor extends C4FMSymbolProcessor
{
    private static final double OUTER_SYMBOL_DEVIATION = 2400.0;
    //Allows for two missed syncs before sync loss
    private static final int MAX_MESSAGE_DIBIT_LENGTH = M17MessageFramer.FRAME_LENGTH * 3 + 2;
    private static final int EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT = M17MessageFramer.FRAME_LENGTH * 2;
    private static final int EQUALIZER_SKIP_TRAINING_FRAME_COUNT = 10;
    //The 8 symbol sync pattern is too short to train a longer equalizer without fitting it to noise
    private static final int EQUALIZER_SYMBOL_LENGTH = 1;
    private static final double TIMING_TRACKING_GAIN = 0.002;
    //Tolerance for transmitters that aren't calibrated to the specified +/-5% deviation
    private static final double GAIN_MINIMUM_FACTOR = 0.75;
    private static final double GAIN_MAXIMUM_FACTOR = 1.35;
    //Default 0.25 noise threshold scaled from P25 deviation (1800 Hz)
    private static final double NOISE_STANDARD_DEVIATION_THRESHOLD = 0.25 * OUTER_SYMBOL_DEVIATION / 1800.0;
    //Ideal sync correlation score is 44.4: 8 x (3PI/4)^2
    private static final float SYNC_THRESHOLD_DETECTED = 29;
    private static final float SYNC_THRESHOLD_OPTIMIZED = 34;
    private static final float SYNC_THRESHOLD_EQUALIZED = 36;
    private static final int SYNC_ACQUISITION_MAX_BIT_ERRORS = 1;
    private final M17MessageFramer mMessageFramer;

    /**
     * Constructs an instance
     * @param feedbackDecoder parent decoder
     * @param messageFramer to receive symbol decisions and sync notifications
     */
    public M17SymbolProcessor(FeedbackDecoder feedbackDecoder, M17MessageFramer messageFramer)
    {
        super(feedbackDecoder, messageFramer, new M17SoftSyncDetector(), new M17SoftSyncDetector());
        mMessageFramer = messageFramer;
    }

    @Override
    protected void syncDetected(ISoftC4FMSyncDetector syncDetector)
    {
        if(syncDetector instanceof M17SoftSyncDetector detector)
        {
            mMessageFramer.setSyncPattern(detector.getDetectedPattern());
        }
    }

    @Override
    protected boolean isSyncDetectionAllowed(int symbolsSinceLastSync)
    {
        if(!mMessageFramer.isLocked())
        {
            mSynchronized = false;
        }

        return mMessageFramer.isSyncAllowed();
    }

    @Override
    public int getSyncAcquisitionMaxBitErrors()
    {
        return SYNC_ACQUISITION_MAX_BIT_ERRORS;
    }

    @Override
    public boolean isDynamicBalanceTrackingRequired()
    {
        return true;
    }

    @Override
    public int getEqualizerSymbolLength()
    {
        return EQUALIZER_SYMBOL_LENGTH;
    }

    @Override
    public double getTimingTrackingGain()
    {
        return TIMING_TRACKING_GAIN;
    }

    @Override
    public int getEqualizerTrainingPeriodDurationSymbolCount()
    {
        return EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT;
    }

    @Override
    public int getEqualizerSkipTrainingFrameCount()
    {
        return EQUALIZER_SKIP_TRAINING_FRAME_COUNT;
    }

    @Override
    public int getMaxMessageDibitLength()
    {
        return MAX_MESSAGE_DIBIT_LENGTH;
    }

    @Override
    public int getSymbolRate()
    {
        return DecodeConfigM17.SYMBOL_RATE;
    }

    @Override
    public double getOuterSymbolDeviation()
    {
        return OUTER_SYMBOL_DEVIATION;
    }

    @Override
    public double getSampleGainMinimumFactor()
    {
        return GAIN_MINIMUM_FACTOR;
    }

    @Override
    public double getSampleGainMaximumFactor()
    {
        return GAIN_MAXIMUM_FACTOR;
    }

    @Override
    public double getNoiseStandardDeviationThreshold()
    {
        return NOISE_STANDARD_DEVIATION_THRESHOLD;
    }

    @Override
    public float getSyncThresholdDetected()
    {
        return SYNC_THRESHOLD_DETECTED;
    }

    @Override
    public float getSyncThresholdOptimized()
    {
        return SYNC_THRESHOLD_OPTIMIZED;
    }

    @Override
    public float getSyncThresholdEqualized()
    {
        return SYNC_THRESHOLD_EQUALIZED;
    }
}
