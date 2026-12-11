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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.dsp.c4fm.C4FMMessageFramer;
import io.github.dsheirer.dsp.c4fm.C4FMSymbolProcessor;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.ysf.sync.YSFSyncDetectorFactory;

/**
 * YSF C4FM symbol processor: symbol timing, gain and balance (equalization), sync detection and symbol decisions.
 *
 * The specification defines wide (+/-2700 Hz) and narrow (+/-1350 Hz) outer symbol deviation, and transmitters in
 * the field exceed the wide deviation (ie a repeater measured at +/-4.1 kHz), so the sample equalizer gain is allowed
 * to range across narrow to beyond wide deviation instead of the default +/-10% of nominal.
 */
public class YSFSymbolProcessor extends C4FMSymbolProcessor
{
    private static final int MAX_MESSAGE_DIBIT_LENGTH = 480;
    private static final int EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT = 480 * 2;
    private static final int EQUALIZER_SKIP_TRAINING_FRAME_COUNT = 10;
    private static final double OUTER_SYMBOL_DEVIATION = 2700.0;
    //Gain range relative to the wide deviation nominal gain: narrow deviation (1350 Hz) up to 5000 Hz.
    private static final double GAIN_MINIMUM_FACTOR = OUTER_SYMBOL_DEVIATION / 5000.0;
    private static final double GAIN_MAXIMUM_FACTOR = OUTER_SYMBOL_DEVIATION / 1250.0;
    //Ideal sync correlation score is 76.5
    //Single (symbol + half symbol) tap equalizer.  The 20 symbol sync pattern is too short to train a longer equalizer
    //without fitting it to noise: on a real repeater recording, 19 taps (the default) failed 4x more frames than 1 tap.
    private static final int EQUALIZER_SYMBOL_LENGTH = 1;
    //Continuous timing tracking between the sync patterns, which are 100 ms apart
    private static final double TIMING_TRACKING_GAIN = 0.002;
    //Loop gain for error free sync detections.  Repeaters show a large frequency transient after key up (ie 800 Hz
    //settling over 2-3 seconds) that the default loop gain (0.05) can't follow; 0.5 halved the failed frames.
    private static final float CLEAN_SYNC_LOOP_GAIN = 0.5f;
    //Default 0.25 noise threshold scaled from P25 deviation to the specified maximum deviation (4950 Hz) relative to the
    //wide outer symbol deviation (2700 Hz)
    private static final double NOISE_STANDARD_DEVIATION_THRESHOLD = 0.25 * 4950.0 / 2700.0;
    private static final float SYNC_THRESHOLD_DETECTED = 46;
    private static final float SYNC_THRESHOLD_OPTIMIZED = 54;
    private static final float SYNC_THRESHOLD_EQUALIZED = 54;

    /**
     * Constructs an instance
     * @param feedbackDecoder parent decoder
     * @param messageFramer to receive symbol decisions and sync notifications
     */
    public YSFSymbolProcessor(FeedbackDecoder feedbackDecoder, C4FMMessageFramer messageFramer)
    {
        super(feedbackDecoder, messageFramer, YSFSyncDetectorFactory.getDetector(), YSFSyncDetectorFactory.getDetector());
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
    public float getCleanSyncLoopGain()
    {
        return CLEAN_SYNC_LOOP_GAIN;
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
        return DecodeConfigYSF.SYMBOL_RATE;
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
