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

/**
 * Soft output maximum likelihood sequence estimator (MLSE) for the FM discriminator output of GMSK BT 0.25.
 *
 * The Gaussian pulse spreads each symbol's frequency deviation into its neighbours, so the discriminator sample at the
 * symbol instant is modelled as a three tap channel:
 *
 *     y[k] = hPrevious * a[k-1] + hCenter * a[k] + hNext * a[k+1] + noise,  a = +/-1
 *
 * A four state trellis (state = a[k-1], a[k]) is decoded with a sliding window max-log forward/backward (BCJR)
 * algorithm.  Forward metrics run continuously, and each block of output symbols is released once a lookahead of
 * later symbols has been received for the backward pass.  The output for each symbol is the max-log likelihood ratio
 * scaled by 1 / (4 * hCenter), so that with no inter-symbol interference the output equals the input sample.
 *
 * The channel taps are tracked with a decision directed least mean squares (LMS) update.
 */
public class MlseEqualizer
{
    private static final int STATES = 4;
    /**
     * Symbols released per block.
     */
    private static final int BLOCK = 32;
    /**
     * Later symbols used by the backward pass before releasing a block.
     */
    private static final int LOOKAHEAD = 16;
    private static final int WINDOW = BLOCK + LOOKAHEAD;
    private static final float INITIAL_CENTER = 1.0f;
    private static final float INITIAL_SIDE = 0.25f;
    private static final float LMS_GAIN = 0.002f;
    private static final float MINIMUM_CENTER = 0.6f;
    private static final float MAXIMUM_CENTER = 1.6f;
    private static final float MAXIMUM_SIDE_RATIO = 0.6f;
    private static final float NEGATIVE = -1e30f;

    private final float[] mSamples = new float[WINDOW];
    //Forward metrics of the state at the start of each window sample (before symbol k+1 is added)
    private final float[][] mForward = new float[WINDOW + 1][STATES];
    private final float[] mOutput = new float[BLOCK + 1];
    private final float[] mBackward = new float[STATES];
    private final float[] mBackwardNext = new float[STATES];
    private final boolean[] mDecisions = new boolean[WINDOW + 1];
    private float mPrevious = INITIAL_SIDE;
    private float mCenter = INITIAL_CENTER;
    private float mNext = INITIAL_SIDE;
    private int mCount;
    private boolean mLastDecision;
    private ISoftSymbolListener mListener;

    /**
     * Listener for the equalized soft symbols.
     */
    public interface ISoftSymbolListener
    {
        /**
         * @param softSymbol likelihood ratio of the symbol, scaled to the input sample units
         * @param equalizedSample received sample with the inter-symbol interference removed (for display)
         */
        void receive(float softSymbol, float equalizedSample);
    }

    /**
     * Constructs an instance
     * @param listener to receive the equalized soft symbols
     */
    public MlseEqualizer(ISoftSymbolListener listener)
    {
        mListener = listener;
        reset();
    }

    /**
     * Resets the trellis and channel estimate.
     */
    public void reset()
    {
        mCount = 0;
        mPrevious = INITIAL_SIDE;
        mCenter = INITIAL_CENTER;
        mNext = INITIAL_SIDE;
        java.util.Arrays.fill(mForward[0], 0.0f);
    }

    public float getPreviousTap()
    {
        return mPrevious;
    }

    public float getCenterTap()
    {
        return mCenter;
    }

    public float getNextTap()
    {
        return mNext;
    }

    /**
     * Symbol value (+1/-1) for bit position of the state: state bit 1 = a[k-1], state bit 0 = a[k].
     */
    private static float symbol(int state, int bit)
    {
        return ((state >> bit) & 1) == 1 ? 1.0f : -1.0f;
    }

    /**
     * Branch metric for the transition from state (a[k-1], a[k]) with the new symbol a[k+1], measuring y[k].
     */
    private float branch(float sample, int state, int input)
    {
        float expected = mPrevious * symbol(state, 1) + mCenter * symbol(state, 0) + mNext * (input == 1 ? 1.0f : -1.0f);
        float error = sample - expected;
        return -error * error;
    }

    /**
     * Processes the next soft symbol sample (gain normalized discriminator sample at the symbol instant).
     */
    public void process(float sample)
    {
        mSamples[mCount] = sample;

        //Forward recursion: the transition into the state (a[k], a[k+1]) measures y[k]
        float[] from = mForward[mCount];
        float[] to = mForward[mCount + 1];
        float max = NEGATIVE;

        for(int next = 0; next < STATES; next++)
        {
            int input = next & 1;
            int center = (next >> 1) & 1;
            int stateA = center;         //a[k-1] = 0
            int stateB = center | 2;     //a[k-1] = 1
            float metricA = from[stateA] + branch(sample, stateA, input);
            float metricB = from[stateB] + branch(sample, stateB, input);
            to[next] = Math.max(metricA, metricB);
            max = Math.max(max, to[next]);
        }

        for(int state = 0; state < STATES; state++)
        {
            to[state] -= max;
        }

        mCount++;

        if(mCount == WINDOW)
        {
            release();
        }
    }

    /**
     * Runs the backward pass over the window and releases the first block of soft symbols, then shifts the window.
     *
     * Window sample index j measures y[j]: the transition from state (a[j-1], a[j]) to (a[j], a[j+1]).  The decision
     * for a[j] is the centre bit of the state before the transition.
     */
    private void release()
    {
        java.util.Arrays.fill(mBackward, 0.0f);

        for(int j = WINDOW - 1; j >= 0; j--)
        {
            float sample = mSamples[j];
            float[] forward = mForward[j];
            float bestOne = NEGATIVE;
            float bestZero = NEGATIVE;

            for(int state = 0; state < STATES; state++)
            {
                float best = NEGATIVE;

                for(int input = 0; input < 2; input++)
                {
                    int next = ((state & 1) << 1) | input;
                    best = Math.max(best, branch(sample, state, input) + mBackward[next]);
                }

                mBackwardNext[state] = best;

                if(j <= BLOCK)
                {
                    float total = forward[state] + best;

                    if((state & 1) == 1)
                    {
                        bestOne = Math.max(bestOne, total);
                    }
                    else
                    {
                        bestZero = Math.max(bestZero, total);
                    }
                }
            }

            float max = Math.max(Math.max(mBackwardNext[0], mBackwardNext[1]), Math.max(mBackwardNext[2], mBackwardNext[3]));

            for(int state = 0; state < STATES; state++)
            {
                mBackward[state] = mBackwardNext[state] - max;
            }

            if(j <= BLOCK)
            {
                mOutput[j] = (bestOne - bestZero) / (4.0f * mCenter);
            }
        }

        for(int j = 0; j <= BLOCK; j++)
        {
            mDecisions[j] = mOutput[j] > 0;
        }

        //Decision directed LMS channel update using the released block's decisions
        for(int j = 1; j < BLOCK - 1; j++)
        {
            float aPrevious = mDecisions[j - 1] ? 1.0f : -1.0f;
            float aCenter = mDecisions[j] ? 1.0f : -1.0f;
            float aNext = mDecisions[j + 1] ? 1.0f : -1.0f;
            float error = mSamples[j] - (mPrevious * aPrevious + mCenter * aCenter + mNext * aNext);
            mPrevious += LMS_GAIN * error * aPrevious;
            mCenter += LMS_GAIN * error * aCenter;
            mNext += LMS_GAIN * error * aNext;
        }

        //Constrain the taps to the shape of the GMSK frequency pulse so that decision errors at low signal to noise
        //ratios can't walk the estimate to a channel that is shifted by a symbol
        mCenter = Math.clamp(mCenter, MINIMUM_CENTER, MAXIMUM_CENTER);
        mPrevious = Math.clamp(mPrevious, 0.0f, MAXIMUM_SIDE_RATIO * mCenter);
        mNext = Math.clamp(mNext, 0.0f, MAXIMUM_SIDE_RATIO * mCenter);

        //The display sample is the received sample with the interference from the neighbouring (decided) symbols
        //removed, normalized by the centre tap, so that it clusters at +/-1 for the symbol view
        for(int j = 0; j < BLOCK; j++)
        {
            float aPrevious = (j == 0 ? mLastDecision : mDecisions[j - 1]) ? 1.0f : -1.0f;
            float aNext = mDecisions[j + 1] ? 1.0f : -1.0f;
            float equalized = (mSamples[j] - mPrevious * aPrevious - mNext * aNext) / mCenter;
            mListener.receive(mOutput[j], equalized);
        }

        mLastDecision = mDecisions[BLOCK - 1];

        //Shift the lookahead samples and their forward metrics to the start of the window
        System.arraycopy(mSamples, BLOCK, mSamples, 0, LOOKAHEAD);

        for(int j = 0; j <= LOOKAHEAD; j++)
        {
            System.arraycopy(mForward[BLOCK + j], 0, mForward[j], 0, STATES);
        }

        mCount = LOOKAHEAD;
    }
}
