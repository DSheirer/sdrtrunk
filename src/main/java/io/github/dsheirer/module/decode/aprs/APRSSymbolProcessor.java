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

package io.github.dsheirer.module.decode.aprs;

import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetector;
import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetectorFactory;
import java.util.Arrays;

/**
 * Soft symbol demodulator for APRS: 1200 baud AFSK with the Bell 202 tones (1200 Hz mark and 2200 Hz space) in 8 kHz FM
 * demodulated audio.
 *
 * Tone detection: the magnitude of each tone is measured with a quadrature correlator.  Transmitters and receivers differ
 * in audio pre-emphasis, so one tone can be much stronger than the other (twist).  The tracked peak of each tone is used
 * to equalize them and to remove the audio level, and the soft value is the difference of the two magnitudes, nominally
 * -1.0 (space) to 1.0 (mark).
 *
 * Symbol timing: a Gardner timing error detector tracks the timing at each tone transition.  Packets are short and
 * start with few flags, so the timing is also aligned at each flag from the position of the flag's two tone
 * transitions.  A second soft sync detector operates on the values midway between the symbols, to detect a flag when the
 * timing is half of a symbol off, where the symbol decisions are the least reliable and the timing error detector is
 * the slowest to converge.
 *
 * Each symbol is sent to the symbol listener, which indicates when the symbol completes an error free flag.
 */
public class APRSSymbolProcessor
{
    /**
     * Listener for soft symbols
     */
    public interface ISymbolListener
    {
        /**
         * Processes a soft symbol
         * @param symbol nominally +/- 1.0, and positive for the mark tone
         * @return true if the symbol completes an error free flag
         */
        boolean process(float symbol);
    }

    public static final double SAMPLE_RATE = 8000.0;
    public static final double SYMBOL_RATE = 1200.0;
    private static final double MARK = 1200.0;
    private static final double SPACE = 2200.0;
    private static final double SAMPLES_PER_SYMBOL = SAMPLE_RATE / SYMBOL_RATE;
    private static final double HALF_SYMBOL = SAMPLES_PER_SYMBOL / 2.0;
    private static final int CORRELATOR_LENGTH = 8;
    private static final int HISTORY_LENGTH = 128;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;
    /* Peak tracking gains, per sample: a rising magnitude is followed within a symbol, and the peak is retained for the
       tone that is only sent for one of every 8 symbols during flags */
    private static final float PEAK_ATTACK_GAIN = 0.2f;
    private static final float PEAK_DECAY_GAIN = 0.001f;
    private static final float MINIMUM_PEAK = 1e-6f;
    private static final float TIMING_GAIN = 0.25f;
    /* Averaging gain of the symbol magnitude, which normalizes the symbols */
    private static final float SYMBOL_LEVEL_GAIN = 0.01f;
    private static final float MINIMUM_SYMBOL_LEVEL = 0.1f;
    /* Sync detection score for a flag midway between the symbols */
    private static final float LAGGING_SYNC_THRESHOLD = 6.5f;
    /* Samples since the last flag after which the next flag is a new acquisition */
    private static final double ACQUISITION_GAP = 24 * SAMPLES_PER_SYMBOL;
    /* Portion of the timing error at a flag that is corrected when the previous flag was recent */
    private static final double TRACKING_ALIGNMENT_GAIN = 0.3;

    private final ISymbolListener mSymbolListener;
    private final APRSSoftSyncDetector mLaggingSyncDetector = APRSSoftSyncDetectorFactory.getDetector();
    private final ToneCorrelator mMark = new ToneCorrelator(MARK);
    private final ToneCorrelator mSpace = new ToneCorrelator(SPACE);
    //Two copies of the audio samples, for wrap-free reads
    private final float[] mAudio = new float[CORRELATOR_LENGTH * 2];
    private final float[] mHistory = new float[HISTORY_LENGTH];
    private int mAudioPointer;
    private long mSampleCount;
    private double mNextSymbol;
    private double mLastFlag;
    private float mPreviousSymbol;
    private float mPreviousMiddle;
    private float mSymbolLevel;

    /**
     * Constructs an instance
     * @param symbolListener to receive soft symbols
     */
    public APRSSymbolProcessor(ISymbolListener symbolListener)
    {
        mSymbolListener = symbolListener;
        reset();
    }

    /**
     * Resets the demodulator
     */
    public void reset()
    {
        Arrays.fill(mAudio, 0.0f);
        Arrays.fill(mHistory, 0.0f);
        mLaggingSyncDetector.reset();
        mMark.reset();
        mSpace.reset();
        mAudioPointer = 0;
        mSampleCount = 0;
        mNextSymbol = SAMPLES_PER_SYMBOL;
        mLastFlag = -ACQUISITION_GAP;
        mPreviousSymbol = 0;
        mPreviousMiddle = 0;
        mSymbolLevel = 1.0f;
    }

    /**
     * Processes a buffer of 8 kHz FM demodulated audio samples.
     */
    public void process(float[] samples)
    {
        for(float sample : samples)
        {
            process(sample);
        }
    }

    private void process(float sample)
    {
        mAudio[mAudioPointer] = sample;
        mAudio[mAudioPointer + CORRELATOR_LENGTH] = sample;
        mAudioPointer = (mAudioPointer + 1) % CORRELATOR_LENGTH;
        float mark = mMark.process(mAudio, mAudioPointer);
        float space = mSpace.process(mAudio, mAudioPointer);

        //Equalize half of the level difference (in decibels) between the tones, that is caused by pre-emphasis and
        //de-emphasis.  Fully equalizing the tones also amplifies the noise of the weaker tone.
        float peak = Math.max(mMark.getPeak(), mSpace.getPeak());
        mHistory[(int)(mSampleCount & HISTORY_MASK)] = mark / (float)Math.sqrt(mMark.getPeak() * peak) -
            space / (float)Math.sqrt(mSpace.getPeak() * peak);
        mNextSymbol -= 1.0;

        if(mNextSymbol <= 0.0)
        {
            //Symbol at a fractional position within the last sample interval
            processSymbol(mSampleCount + mNextSymbol);
        }

        mSampleCount++;
    }

    /**
     * Processes the symbol at the position.
     * @param position in samples
     */
    private void processSymbol(double position)
    {
        float middle = interpolate(position - HALF_SYMBOL);
        float symbol = interpolate(position);
        mNextSymbol += SAMPLES_PER_SYMBOL;

        //Gardner timing error at a tone transition: negative when sampling late
        if((symbol > 0) != (mPreviousSymbol > 0))
        {
            float level = mSymbolLevel * mSymbolLevel * 2.0f;
            mNextSymbol += TIMING_GAIN * Math.clamp(middle * (mPreviousSymbol - symbol) / level, -1.0f, 1.0f);
        }

        mSymbolLevel += SYMBOL_LEVEL_GAIN * (Math.abs(symbol) - mSymbolLevel);
        mSymbolLevel = Math.max(mSymbolLevel, MINIMUM_SYMBOL_LEVEL);
        float normalizedMiddle = Math.clamp(middle / mSymbolLevel, -1.0f, 1.0f);
        float lagging = mLaggingSyncDetector.process(APRSSoftSyncDetector.decodeNRZI(mPreviousMiddle, normalizedMiddle));
        mPreviousMiddle = normalizedMiddle;
        mPreviousSymbol = symbol;

        if(mSymbolListener.process(symbol / mSymbolLevel))
        {
            align(position, position - mLastFlag > ACQUISITION_GAP ? 1.0 : TRACKING_ALIGNMENT_GAIN);
        }
        else if(lagging > LAGGING_SYNC_THRESHOLD && position - mLastFlag > ACQUISITION_GAP)
        {
            align(position - HALF_SYMBOL, 1.0);
        }
    }

    /**
     * Aligns the symbol timing with a flag.  The flag's tone transitions are at the start of its first and last symbols.
     * One is from mark to space and the other is from space to mark, so averaging the two position errors cancels the
     * error from an offset between the tone levels.
     * @param position of the last symbol of the flag, in samples
     * @param gain portion of the error to correct
     */
    private void align(double position, double gain)
    {
        mLastFlag = position;
        double last = getTransitionError(position - HALF_SYMBOL);
        double first = getTransitionError(position - HALF_SYMBOL - 7.0 * SAMPLES_PER_SYMBOL);

        if(Double.isNaN(first) || Double.isNaN(last))
        {
            return;
        }

        //Shift the next symbol onto the flag's timing by up to half a symbol, without adding or dropping a symbol
        double shift = position + (first + last) / 2.0 - (mSampleCount + mNextSymbol);
        shift -= SAMPLES_PER_SYMBOL * Math.rint(shift / SAMPLES_PER_SYMBOL);
        mNextSymbol += gain * shift;
    }

    /**
     * Finds the zero crossing that is nearest to the expected position of a tone transition.
     * @param expected position in samples
     * @return difference from the expected position, in samples, or NaN if there isn't a crossing within half a symbol
     */
    private double getTransitionError(double expected)
    {
        double error = Double.NaN;

        for(long x = (long)Math.ceil(expected - HALF_SYMBOL); x < Math.min(expected + HALF_SYMBOL, mSampleCount); x++)
        {
            float a = mHistory[(int)(x & HISTORY_MASK)];
            float b = mHistory[(int)((x + 1) & HISTORY_MASK)];

            if((a > 0) != (b > 0))
            {
                double candidate = x + a / (a - b) - expected;

                if(Double.isNaN(error) || Math.abs(candidate) < Math.abs(error))
                {
                    error = candidate;
                }
            }
        }

        return error;
    }

    /**
     * Soft value at a fractional position, by linear interpolation.
     */
    private float interpolate(double position)
    {
        long whole = (long)Math.floor(position);
        float fraction = (float)(position - whole);
        float a = mHistory[(int)(whole & HISTORY_MASK)];
        float b = mHistory[(int)((whole + 1) & HISTORY_MASK)];
        return a + fraction * (b - a);
    }

    /**
     * Quadrature correlator for a tone, that also tracks the peak magnitude.
     */
    private static class ToneCorrelator
    {
        private final float[] mInphase = new float[CORRELATOR_LENGTH];
        private final float[] mQuadrature = new float[CORRELATOR_LENGTH];
        private float mPeak;

        /**
         * Constructs an instance
         * @param frequency of the tone
         */
        ToneCorrelator(double frequency)
        {
            double center = (CORRELATOR_LENGTH - 1) / 2.0;
            double inphaseSum = 0;

            for(int x = 0; x < CORRELATOR_LENGTH; x++)
            {
                double angle = 2.0 * Math.PI * frequency * (x - center) / SAMPLE_RATE;
                mInphase[x] = (float)Math.cos(angle);
                mQuadrature[x] = (float)Math.sin(angle);
                inphaseSum += mInphase[x];
            }

            //Remove the response to a DC offset, which is the carrier frequency error.  The quadrature component is odd
            //symmetric and doesn't have a DC response.
            for(int x = 0; x < CORRELATOR_LENGTH; x++)
            {
                mInphase[x] -= (float)(inphaseSum / CORRELATOR_LENGTH);
            }
        }

        void reset()
        {
            mPeak = MINIMUM_PEAK;
        }

        /**
         * Correlates the tone
         * @param audio samples
         * @param offset to the oldest sample
         * @return tone magnitude
         */
        float process(float[] audio, int offset)
        {
            float i = 0;
            float q = 0;

            for(int x = 0; x < CORRELATOR_LENGTH; x++)
            {
                i += audio[offset + x] * mInphase[x];
                q += audio[offset + x] * mQuadrature[x];
            }

            float magnitude = (float)Math.sqrt(i * i + q * q);
            mPeak += (magnitude > mPeak ? PEAK_ATTACK_GAIN : PEAK_DECAY_GAIN) * (magnitude - mPeak);
            mPeak = Math.max(mPeak, MINIMUM_PEAK);
            return magnitude;
        }

        /**
         * Tracked peak magnitude of the tone
         */
        float getPeak()
        {
            return mPeak;
        }
    }
}
