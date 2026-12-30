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
package io.github.dsheirer.module.decode.tonealert;

import org.slf4j.LoggerFactory;

/**
 * Two-tone sequential (Quick Call II / Minitor style) page detector for 8 kHz demodulated audio.
 *
 * Audio is processed in 50 ms blocks.  Each block's dominant frequency is estimated from interpolated zero crossings
 * and the block only counts as a tone when a Goertzel measurement at that frequency holds most of the block energy,
 * which rejects voice and noise.  A page is detected when tone A lasts the minimum A duration and is followed by
 * tone B for the minimum B duration.  The detector re-arms when tone B ends, so a repeated A/B page is detected again.
 */
public class TwoToneDetector
{
    public static final double SAMPLE_RATE = 8000.0;
    public static final int BLOCK_SIZE = 400;
    public static final double BLOCK_MILLISECONDS = 1000.0 * BLOCK_SIZE / SAMPLE_RATE;
    public static final double DEFAULT_TOLERANCE_PERCENT = 1.5;
    public static final int DEFAULT_MINIMUM_A_MILLISECONDS = 300;
    public static final int DEFAULT_MINIMUM_B_MILLISECONDS = 300;
    private static final double MINIMUM_PURITY = 0.7;
    private static final double MINIMUM_RMS = 0.005;
    private static final double HIGH_PASS_CUTOFF = 250.0;
    private static final int MAXIMUM_MISSED_BLOCKS = 1;
    private static final int MAXIMUM_GAP_BLOCKS = 6;

    public interface Listener
    {
        /**
         * Tone A was followed by tone B for the minimum duration.  Tone B may still be sounding.
         */
        void twoToneDetected();

        /**
         * Tone B of a detected page ended.
         */
        void twoToneEnded();
    }

    /**
     * Receives the measurement of every block, for logging all tones heard on the channel.
     */
    public interface BlockListener
    {
        /**
         * @param frequency estimate of the block, or 0 when it had no usable tone
         * @param tone true when the block is a clean tone at the frequency
         */
        void block(double frequency, boolean tone);

        /**
         * The audio stopped, for example when the carrier drops.
         */
        void reset();
    }

    private enum State {IDLE, A_TONE, A_COMPLETE, B_TONE, B_MATCHED}

    private enum Classification {A, B, NONE}

    private final double mToneA;
    private final double mToneB;
    private final double mTolerance;
    private final boolean mSameTone;
    private final int mMinimumABlocks;
    private final int mMinimumBBlocks;
    private final int mLongToneBlocks;
    private Listener mListener;
    private BlockListener mBlockListener;
    private final float[] mBlock = new float[BLOCK_SIZE];
    private int mBlockPointer;
    private State mState = State.IDLE;
    private int mToneCount;
    private int mMissedCount;
    private double mLastFrequency;
    private double mLastPurity;

    //High-pass biquad that removes CTCSS and hum below the paging tone range
    private final double mB0;
    private final double mB1;
    private final double mB2;
    private final double mA1;
    private final double mA2;
    private double mX1;
    private double mX2;
    private double mY1;
    private double mY2;

    /**
     * Constructs an instance
     * @param toneA frequency in hertz
     * @param toneB frequency in hertz, may equal tone A for a single long tone page
     * @param tolerancePercent allowed deviation from each tone frequency
     * @param minimumAMilliseconds minimum duration of tone A
     * @param minimumBMilliseconds minimum duration of tone B
     * @param listener to receive detections
     */
    public TwoToneDetector(double toneA, double toneB, double tolerancePercent, int minimumAMilliseconds,
                           int minimumBMilliseconds, Listener listener)
    {
        if(toneA <= HIGH_PASS_CUTOFF || toneA >= SAMPLE_RATE / 2 || toneB <= HIGH_PASS_CUTOFF ||
            toneB >= SAMPLE_RATE / 2)
        {
            throw new IllegalArgumentException("Tone frequencies must be between " + HIGH_PASS_CUTOFF + " and " +
                (SAMPLE_RATE / 2) + " Hz: A=" + toneA + " B=" + toneB);
        }

        mToneA = toneA;
        mToneB = toneB;
        mTolerance = tolerancePercent / 100.0;
        mSameTone = Math.abs(toneA - toneB) <= toneA * mTolerance;
        mMinimumABlocks = Math.max(1, (int)Math.ceil(minimumAMilliseconds / BLOCK_MILLISECONDS));
        mMinimumBBlocks = Math.max(1, (int)Math.ceil(minimumBMilliseconds / BLOCK_MILLISECONDS));
        mLongToneBlocks = 0;
        mListener = listener;

        double w0 = 2.0 * Math.PI * HIGH_PASS_CUTOFF / SAMPLE_RATE;
        double alpha = Math.sin(w0) / (2.0 * Math.sqrt(0.5));
        double cos = Math.cos(w0);
        double a0 = 1.0 + alpha;
        mB0 = (1.0 + cos) / 2.0 / a0;
        mB1 = -(1.0 + cos) / a0;
        mB2 = mB0;
        mA1 = -2.0 * cos / a0;
        mA2 = (1.0 - alpha) / a0;
    }

    /**
     * Detector for a single long tone page.
     * @param frequency in hertz
     * @param tolerancePercent allowed deviation
     * @param minimumMilliseconds shortest long tone that counts as a page
     * @param listener to receive detections
     */
    public static TwoToneDetector forLongTone(double frequency, double tolerancePercent, int minimumMilliseconds,
                                              Listener listener)
    {
        return new TwoToneDetector(frequency, tolerancePercent, minimumMilliseconds, listener);
    }

    private TwoToneDetector(double frequency, double tolerancePercent, int minimumMilliseconds, Listener listener)
    {
        if(frequency <= HIGH_PASS_CUTOFF || frequency >= SAMPLE_RATE / 2)
        {
            throw new IllegalArgumentException("Long tone frequency must be between " + HIGH_PASS_CUTOFF + " and " +
                (SAMPLE_RATE / 2) + " Hz: " + frequency);
        }

        mToneA = frequency;
        mToneB = frequency;
        mTolerance = tolerancePercent / 100.0;
        mSameTone = true;
        mMinimumABlocks = 1;
        mMinimumBBlocks = 1;
        mLongToneBlocks = Math.max(1, (int)Math.ceil(minimumMilliseconds / BLOCK_MILLISECONDS));
        mListener = listener;

        double w0 = 2.0 * Math.PI * HIGH_PASS_CUTOFF / SAMPLE_RATE;
        double alpha = Math.sin(w0) / (2.0 * Math.sqrt(0.5));
        double cos = Math.cos(w0);
        double a0 = 1.0 + alpha;
        mB0 = (1.0 + cos) / 2.0 / a0;
        mB1 = -(1.0 + cos) / a0;
        mB2 = mB0;
        mA1 = -2.0 * cos / a0;
        mA2 = (1.0 - alpha) / a0;
    }

    /**
     * Sets the listener notified when a page is detected or ends.
     */
    public void setDetectionListener(Listener listener)
    {
        mListener = listener;
    }

    /**
     * Sets the listener that receives the measurement of every block.  A listener error disables the listener and
     * doesn't affect page detection.
     */
    public void setBlockListener(BlockListener listener)
    {
        mBlockListener = listener;
    }

    /**
     * Processes a buffer of 8 kHz demodulated audio.
     */
    public void process(float[] audio)
    {
        for(float sample : audio)
        {
            double y = mB0 * sample + mB1 * mX1 + mB2 * mX2 - mA1 * mY1 - mA2 * mY2;

            //A NaN or infinite sample would otherwise stay in the filter state and stop all detection
            if(!Double.isFinite(y))
            {
                mX1 = mX2 = mY1 = mY2 = 0;
                sample = 0;
                y = 0;
            }

            mX2 = mX1;
            mX1 = sample;
            mY2 = mY1;
            mY1 = y;
            mBlock[mBlockPointer++] = (float)y;

            if(mBlockPointer == BLOCK_SIZE)
            {
                mBlockPointer = 0;
                processBlock();
            }
        }
    }

    /**
     * Clears the detector state, for example when the carrier drops.  Ends a detected page.
     */
    public void reset()
    {
        boolean matched = mState == State.B_MATCHED;
        mState = State.IDLE;
        mToneCount = 0;
        mMissedCount = 0;
        mBlockPointer = 0;
        mX1 = mX2 = mY1 = mY2 = 0;

        if(matched && mListener != null)
        {
            mListener.twoToneEnded();
        }

        if(mBlockListener != null)
        {
            try
            {
                mBlockListener.reset();
            }
            catch(RuntimeException e)
            {
                blockListenerError(e);
            }
        }
    }

    private void blockListenerError(RuntimeException e)
    {
        mBlockListener = null;
        LoggerFactory.getLogger(TwoToneDetector.class).error("Station alert - tone log error, tone log stopped", e);
    }

    /**
     * @return true while a detected page's tone B is still sounding
     */
    public boolean isMatched()
    {
        return mState == State.B_MATCHED;
    }

    /**
     * Frequency estimate of the most recent block, or 0 when it had no usable tone.
     */
    public double getLastFrequency()
    {
        return mLastFrequency;
    }

    /**
     * Fraction of the most recent block's energy at its estimated frequency.
     */
    public double getLastPurity()
    {
        return mLastPurity;
    }

    private void processBlock()
    {
        Classification classification = classify();

        if(mBlockListener != null)
        {
            try
            {
                mBlockListener.block(mLastFrequency, mLastFrequency > 0 && mLastPurity >= MINIMUM_PURITY);
            }
            catch(RuntimeException e)
            {
                blockListenerError(e);
            }
        }

        switch(mState)
        {
            case IDLE:
                if(classification == Classification.A)
                {
                    mState = State.A_TONE;
                    mToneCount = 1;
                    mMissedCount = 0;
                    checkSameToneMatch();
                }
                break;
            case A_TONE:
                if(classification == Classification.A)
                {
                    mToneCount++;
                    mMissedCount = 0;

                    if(mSameTone)
                    {
                        checkSameToneMatch();
                    }
                    else if(mToneCount >= mMinimumABlocks)
                    {
                        mState = State.A_COMPLETE;
                    }
                }
                else if(++mMissedCount > MAXIMUM_MISSED_BLOCKS)
                {
                    mState = State.IDLE;
                }
                break;
            case A_COMPLETE:
                if(classification == Classification.A)
                {
                    mMissedCount = 0;
                }
                else if(classification == Classification.B)
                {
                    mState = State.B_TONE;
                    mToneCount = 1;
                    mMissedCount = 0;
                    checkBMatch();
                }
                else if(++mMissedCount > MAXIMUM_GAP_BLOCKS)
                {
                    mState = State.IDLE;
                }
                break;
            case B_TONE:
                if(classification == Classification.B)
                {
                    mToneCount++;
                    mMissedCount = 0;
                    checkBMatch();
                }
                else if(++mMissedCount > MAXIMUM_MISSED_BLOCKS)
                {
                    mState = State.IDLE;
                }
                break;
            case B_MATCHED:
                if(classification == Classification.B || (mSameTone && classification == Classification.A))
                {
                    mMissedCount = 0;
                }
                else if(classification == Classification.A && !mSameTone)
                {
                    //A repeated page that starts right after tone B.  Leave B_MATCHED before the ended
                    //callback so a listener that checks isMatched() does not see this page as still sounding.
                    mState = State.A_TONE;
                    mToneCount = 1;
                    mMissedCount = 0;

                    if(mListener != null)
                    {
                        mListener.twoToneEnded();
                    }
                }
                else if(++mMissedCount > MAXIMUM_MISSED_BLOCKS)
                {
                    mState = State.IDLE;

                    if(mListener != null)
                    {
                        mListener.twoToneEnded();
                    }
                }
                break;
        }
    }

    private void checkBMatch()
    {
        if(mToneCount >= mMinimumBBlocks)
        {
            mState = State.B_MATCHED;
            mMissedCount = 0;

            if(mListener != null)
            {
                mListener.twoToneDetected();
            }
        }
    }

    private void checkSameToneMatch()
    {
        int needed = mLongToneBlocks > 0 ? mLongToneBlocks : mMinimumABlocks + mMinimumBBlocks;

        if(mSameTone && mToneCount >= needed)
        {
            mState = State.B_MATCHED;
            mMissedCount = 0;

            if(mListener != null)
            {
                mListener.twoToneDetected();
            }
        }
    }

    private Classification classify()
    {
        mLastFrequency = 0;
        mLastPurity = 0;

        double energy = 0;

        for(float sample : mBlock)
        {
            energy += sample * sample;
        }

        if(Math.sqrt(energy / BLOCK_SIZE) < MINIMUM_RMS)
        {
            return Classification.NONE;
        }

        double frequency = estimateFrequency();

        if(frequency > 0)
        {
            double purity = purity(frequency, energy);
            mLastFrequency = frequency;
            mLastPurity = purity;

            if(purity >= MINIMUM_PURITY)
            {
                //Tone B is checked first so that a same-tone page counts its whole length as tone A
                if(!mSameTone && Math.abs(frequency - mToneB) <= mToneB * mTolerance)
                {
                    return Classification.B;
                }

                if(Math.abs(frequency - mToneA) <= mToneA * mTolerance)
                {
                    return Classification.A;
                }

                return Classification.NONE;
            }
        }

        //A noise spike adds a zero crossing and moves the estimate about 20 Hz, which is a null of the 50 ms block,
        //so a page tone that failed the estimate is measured at its own frequency
        if(!mSameTone && matchesExactly(mToneB, energy))
        {
            return Classification.B;
        }

        if(matchesExactly(mToneA, energy))
        {
            return Classification.A;
        }

        return Classification.NONE;
    }

    private boolean matchesExactly(double tone, double energy)
    {
        double purity = purity(tone, energy);

        if(purity >= MINIMUM_PURITY)
        {
            mLastFrequency = tone;
            mLastPurity = purity;
            return true;
        }

        return false;
    }

    private double purity(double frequency, double energy)
    {
        return goertzelPower(frequency) * 2.0 / (BLOCK_SIZE * energy);
    }

    /**
     * Estimates the block frequency from the time between the first and last rising zero crossings.
     */
    private double estimateFrequency()
    {
        double first = -1;
        double last = -1;
        int crossings = 0;

        for(int x = 1; x < BLOCK_SIZE; x++)
        {
            float previous = mBlock[x - 1];
            float current = mBlock[x];

            if(previous < 0 && current >= 0)
            {
                double position = x - 1 + previous / (previous - current);

                if(first < 0)
                {
                    first = position;
                }
                else
                {
                    crossings++;
                }

                last = position;
            }
        }

        if(crossings < 2 || last <= first)
        {
            return 0;
        }

        return crossings * SAMPLE_RATE / (last - first);
    }

    private double goertzelPower(double frequency)
    {
        double coefficient = 2.0 * Math.cos(2.0 * Math.PI * frequency / SAMPLE_RATE);
        double s1 = 0;
        double s2 = 0;

        for(float sample : mBlock)
        {
            double s = sample + coefficient * s1 - s2;
            s2 = s1;
            s1 = s;
        }

        return s1 * s1 + s2 * s2 - coefficient * s1 * s2;
    }
}
