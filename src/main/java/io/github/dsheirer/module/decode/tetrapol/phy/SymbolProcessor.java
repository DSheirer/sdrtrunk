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

package io.github.dsheirer.module.decode.tetrapol.phy;

import io.github.dsheirer.module.decode.FeedbackDecoder;

/**
 * TETRAPOL GMSK symbol processor.  Converts FM discriminator samples (radians per sample) into soft symbols for the
 * frame synchronizer.
 *
 * - Balance: the discriminator DC offset (residual carrier frequency offset) is tracked with a slow average since the
 *   scrambled TETRAPOL symbol stream is balanced.  The offset is sent to the feedback decoder as a PLL error so that the
 *   channel mixer can correct it.
 * - Timing: Gardner timing error detector with linear interpolation of the sample buffer.
 * - Gain: soft symbols are normalized by the average symbol magnitude and clipped.
 */
public class SymbolProcessor
{
    private static final int BUFFER_LENGTH = 64;
    private static final float SOFT_SYMBOL_LIMIT = 2.0f;
    /**
     * Limits discriminator clicks at the MLSE equalizer input.
     */
    private static final float EQUALIZER_INPUT_LIMIT = 3.0f;
    private static final float BALANCE_TIME_CONSTANT_SYMBOLS = 320.0f;
    private static final float BALANCE_ACQUISITION_TIME_CONSTANT_SYMBOLS = 40.0f;
    private static final float GAIN_TIME_CONSTANT_SYMBOLS = 200.0f;
    /**
     * Gardner timing loop gain as a fraction of a symbol period per unit of normalized timing error.
     */
    private static final float TIMING_GAIN = 0.01f;
    /**
     * Maximum timing adjustment per symbol as a fraction of a symbol period.
     */
    private static final float MAX_TIMING_ADJUSTMENT = 0.05f;
    /**
     * Interval for sending balance measurements as PLL error feedback.
     */
    private static final int PLL_FEEDBACK_INTERVAL_SYMBOLS = 800;
    private static final float HALF_PI = (float)(Math.PI / 2.0);

    private final FeedbackDecoder mFeedbackDecoder;
    private final FrameSynchronizer mFrameSynchronizer;
    private final float[] mBuffer = new float[BUFFER_LENGTH * 2];
    private int mBufferPointer;
    private float mSamplesPerSymbol = 6.25f;
    /**
     * Position of the next symbol sample measured backwards from the most recent sample (in samples).
     */
    private double mSymbolCountdown;
    private float mBalance;
    private float mGain = 1.0f;
    private float mPreviousSymbol;
    private int mSymbolsSinceFeedback;
    private int mSampleCount;
    private final MlseEqualizer mEqualizer = new MlseEqualizer(this::deliver);
    private boolean mEqualizerEnabled = true;

    /**
     * Constructs an instance
     * @param feedbackDecoder to receive PLL errors and symbols for display
     * @param frameSynchronizer to receive soft symbols
     */
    public SymbolProcessor(FeedbackDecoder feedbackDecoder, FrameSynchronizer frameSynchronizer)
    {
        mFeedbackDecoder = feedbackDecoder;
        mFrameSynchronizer = frameSynchronizer;
        mSymbolCountdown = mSamplesPerSymbol;
    }

    /**
     * Sets the samples per symbol (should be at least 4)
     */
    public void setSamplesPerSymbol(float samplesPerSymbol)
    {
        mSamplesPerSymbol = samplesPerSymbol;
        mSymbolCountdown = samplesPerSymbol;
    }

    /**
     * Enables or disables the MLSE equalizer.  When disabled, the soft symbols are the gain normalized discriminator
     * samples at the symbol instants.
     */
    public void setEqualizerEnabled(boolean enabled)
    {
        mEqualizerEnabled = enabled;
        mEqualizer.reset();
    }

    /**
     * Indicates if the MLSE equalizer is enabled.
     */
    public boolean isEqualizerEnabled()
    {
        return mEqualizerEnabled;
    }

    /**
     * MLSE equalizer (for testing)
     */
    public MlseEqualizer getEqualizer()
    {
        return mEqualizer;
    }

    /**
     * Resets the balance tracking, for example after a frequency change.
     */
    public void resetBalance()
    {
        mBalance = 0.0f;
    }

    /**
     * Current balance (DC offset) in radians per sample.
     */
    public float getBalance()
    {
        return mBalance;
    }

    /**
     * Interpolated sample at the position that is delay samples before the most recent sample.
     */
    private float sampleAt(double delay)
    {
        int whole = (int)Math.floor(delay);
        float fraction = (float)(delay - whole);
        //The most recent sample is at mBufferPointer + BUFFER_LENGTH - 1
        int newer = mBufferPointer + BUFFER_LENGTH - 1 - whole;
        float a = mBuffer[newer];
        float b = mBuffer[newer - 1];
        return a + (b - a) * fraction;
    }

    /**
     * Processes the FM demodulated samples.
     * @param samples in radians per sample
     */
    public void process(float[] samples)
    {
        float maxDelay = BUFFER_LENGTH - 2;
        float balanceAlpha = 1.0f / ((mFrameSynchronizer.isSynchronized() ? BALANCE_TIME_CONSTANT_SYMBOLS :
            BALANCE_ACQUISITION_TIME_CONSTANT_SYMBOLS) * mSamplesPerSymbol);
        float gainAlpha = 1.0f / GAIN_TIME_CONSTANT_SYMBOLS;

        for(float sample : samples)
        {
            mBuffer[mBufferPointer] = sample;
            mBuffer[mBufferPointer + BUFFER_LENGTH] = sample;
            mBufferPointer++;

            if(mBufferPointer >= BUFFER_LENGTH)
            {
                mBufferPointer = 0;
            }

            mBalance += (sample - mBalance) * balanceAlpha;
            mSampleCount++;
            mSymbolCountdown -= 1.0;

            //Sample the symbol when the countdown passes zero, with the symbol position between the two most recent
            //samples.  The mid-symbol position is half a symbol earlier.
            if(mSymbolCountdown <= 0)
            {
                double delay = -mSymbolCountdown;
                double midDelay = delay + mSamplesPerSymbol / 2.0;

                if(midDelay >= maxDelay || mSampleCount < BUFFER_LENGTH)
                {
                    mSymbolCountdown += mSamplesPerSymbol;
                    continue;
                }

                float symbol = sampleAt(delay) - mBalance;
                float mid = sampleAt(midDelay) - mBalance;
                float magnitude = Math.abs(symbol);
                mGain += (magnitude - mGain) * gainAlpha;

                if(mGain < 1e-6f)
                {
                    mGain = 1e-6f;
                }

                //Gardner timing error: positive when sampling late
                float error = mid * (symbol - mPreviousSymbol) / (mGain * mGain);
                error = Math.clamp(error, -4.0f, 4.0f);
                mPreviousSymbol = symbol;

                float adjustment = Math.clamp(error * TIMING_GAIN, -MAX_TIMING_ADJUSTMENT, MAX_TIMING_ADJUSTMENT);
                mSymbolCountdown += mSamplesPerSymbol * (1.0f - adjustment);

                if(mEqualizerEnabled)
                {
                    mEqualizer.process(Math.clamp(symbol / mGain, -EQUALIZER_INPUT_LIMIT, EQUALIZER_INPUT_LIMIT));
                }
                else
                {
                    deliver(symbol / mGain, symbol / mGain);
                }
            }
        }
    }

    /**
     * Delivers a soft symbol to the display and the frame synchronizer, and sends PLL feedback while synchronized.
     * @param symbol gain normalized soft symbol
     * @param display value for the symbol view, normalized so that the ideal symbols are +/-1
     */
    private void deliver(float symbol, float display)
    {
        float soft = Math.clamp(symbol, -SOFT_SYMBOL_LIMIT, SOFT_SYMBOL_LIMIT);
        mFeedbackDecoder.broadcast(Math.clamp(display, -SOFT_SYMBOL_LIMIT, SOFT_SYMBOL_LIMIT) * HALF_PI);
        mFrameSynchronizer.process(soft);

        if(mFrameSynchronizer.isSynchronized())
        {
            mSymbolsSinceFeedback++;

            if(mSymbolsSinceFeedback >= PLL_FEEDBACK_INTERVAL_SYMBOLS && mFrameSynchronizer.getGoodFrameCount() > 2)
            {
                mSymbolsSinceFeedback = 0;
                //Balance is the measured frequency offset (radians per sample), so the correction is negative
                mFeedbackDecoder.processPLLError(-mBalance);
            }
        }
        else
        {
            mSymbolsSinceFeedback = 0;
        }
    }
}
