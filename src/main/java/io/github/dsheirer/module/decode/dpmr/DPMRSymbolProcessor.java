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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.dsp.c4fm.C4FMSymbolProcessor;
import io.github.dsheirer.dsp.c4fm.ISoftC4FMSyncDetector;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.dpmr.sync.DPMRSoftSyncDetector;
import io.github.dsheirer.module.decode.dpmr.sync.DPMRSyncPattern;

/**
 * dPMR symbol processor: 2400 symbols per second 4FSK (+/-1050 Hz outer deviation) with four 12-symbol sync patterns.
 * The FS1 and FS4 patterns are 24 symbols long and the soft sync detector correlates against their final 12 symbols;
 * the message framer verifies their leading 12 symbols.
 */
public class DPMRSymbolProcessor extends C4FMSymbolProcessor
{
    private static final int SYMBOL_RATE = 2400;
    private static final double OUTER_SYMBOL_DEVIATION = 1050.0;
    //Sync patterns repeat every 384 symbols (FS2 or FS3) within a superframe transmission.
    private static final int SUPERFRAME_SYNC_INTERVAL = 384;
    //Shortest interval from a header (FS1) or packet header (FS4) to the next sync (FS2 at 144 symbols)
    private static final int HEADER_SYNC_MINIMUM_INTERVAL = 142;
    //Once synchronized to superframes, sync detections are only allowed within this many symbols of the interval.
    private static final int SYNC_WINDOW_SYMBOLS = 2;
    //Allows one missed superframe sync before declaring sync loss
    private static final int MAX_SUPERFRAME_DIBIT_LENGTH = SUPERFRAME_SYNC_INTERVAL * 2 + SYNC_WINDOW_SYMBOLS * 2;
    //Header to sync (144), powersave header (192) and beacon (264) intervals
    private static final int MAX_HEADER_DIBIT_LENGTH = 280;
    private static final int EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT = SUPERFRAME_SYNC_INTERVAL * 3;
    private static final int EQUALIZER_SKIP_TRAINING_FRAME_COUNT = 10;
    //Equalizer span in symbols.  Testing against the recording: 5 yields the most valid control channels and error free
    //vocoder frames (1, 3, 7, 9 and 11 were all worse).
    private static final int EQUALIZER_SYMBOL_LENGTH = 5;
    //Sync thresholds: ideal correlation for a 12 symbol pattern is 12 x (3PI/4)^2 = 66.6.  Testing against a dPMR
    //recording with injected noise (in-band SNR): raising the optimized threshold from 48 to 54 increased valid
    //control channels at 9 dB from 231 to 267 (of 360), since false sync detections disrupt the superframe framing.
    //Lower thresholds (36 - 42) lost control channels at every SNR and 56+ lost them at 9 dB.
    private static final float SYNC_THRESHOLD_DETECTED = 50;
    private static final float SYNC_THRESHOLD_OPTIMIZED = 54;
    private static final float SYNC_THRESHOLD_EQUALIZED = 54;
    //Maximum bit errors (of 24) in a detected sync pattern while acquiring.
    private static final int SYNC_ACQUISITION_MAX_BIT_ERRORS = 4;
    private final DPMRMessageFramer mMessageFramer;
    private DPMRSyncPattern mLastPattern = DPMRSyncPattern.FS3;

    /**
     * Constructs an instance
     * @param feedbackDecoder for PLL frequency error feedback
     * @param messageFramer to receive the symbol decisions and sync notifications
     */
    public DPMRSymbolProcessor(FeedbackDecoder feedbackDecoder, DPMRMessageFramer messageFramer)
    {
        super(feedbackDecoder, messageFramer, new DPMRSoftSyncDetector(), new DPMRSoftSyncDetector());
        mMessageFramer = messageFramer;
    }

    @Override
    protected void syncDetected(ISoftC4FMSyncDetector syncDetector)
    {
        if(syncDetector instanceof DPMRSoftSyncDetector detector)
        {
            mLastPattern = detector.getDetectedPattern();
            mMessageFramer.setSyncPattern(mLastPattern);
        }
    }

    @Override
    protected boolean isSyncDetectionAllowed(int symbolsSinceLastSync)
    {
        if(!mSynchronized)
        {
            return true;
        }

        return switch(mLastPattern)
        {
            case FS2 ->
            {
                int offset = symbolsSinceLastSync % SUPERFRAME_SYNC_INTERVAL;
                yield Math.min(offset, SUPERFRAME_SYNC_INTERVAL - offset) <= SYNC_WINDOW_SYMBOLS;
            }
            case FS1, FS4 -> symbolsSinceLastSync >= HEADER_SYNC_MINIMUM_INTERVAL;
            default -> true;
        };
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
    public int getMaxMessageDibitLength()
    {
        return mLastPattern == DPMRSyncPattern.FS2 ? MAX_SUPERFRAME_DIBIT_LENGTH : MAX_HEADER_DIBIT_LENGTH;
    }

    @Override
    public int getEqualizerTrainingPeriodDurationSymbolCount()
    {
        return EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT;
    }

    @Override
    public int getEqualizerSymbolLength()
    {
        return EQUALIZER_SYMBOL_LENGTH;
    }

    @Override
    public int getEqualizerSkipTrainingFrameCount()
    {
        return EQUALIZER_SKIP_TRAINING_FRAME_COUNT;
    }

    @Override
    public int getSymbolRate()
    {
        return SYMBOL_RATE;
    }

    @Override
    public double getOuterSymbolDeviation()
    {
        return OUTER_SYMBOL_DEVIATION;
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
