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

/**
 * DTMF (touch tone) candidate: detects DTMF digits in the FM audio with Goertzel filters at the eight DTMF tones.
 *
 * A 25.6 ms frame (205 samples at 8 kHz) holds a digit when its strongest low group tone and strongest high group tone
 * each stand 8 dB above the other tones of their group, together carry most of the frame's energy, and are within the
 * twist limits of each other (high tone 8 dB below to 4 dB above the low tone).  A digit counts once it holds for two
 * frames after a frame without it.  Digits less than 1.5 seconds apart form a sequence, which is the detail.
 */
public class DTMFCandidate extends ProtocolCandidate
{
    private static final double SAMPLE_RATE = 8000.0;
    private static final int FRAME = 205;
    private static final double[] LOW = {697, 770, 852, 941};
    private static final double[] HIGH = {1209, 1336, 1477, 1633};
    private static final char[][] DIGITS = {
        {'1', '2', '3', 'A'},
        {'4', '5', '6', 'B'},
        {'7', '8', '9', 'C'},
        {'*', '0', '#', 'D'}};
    private static final double GROUP_RATIO = 6.3;
    private static final double ENERGY_SHARE = 0.6;
    private static final int SEQUENCE_GAP_FRAMES = (int)(1.5 * SAMPLE_RATE / FRAME);

    private final double[] mLowCoefficients = new double[4];
    private final double[] mHighCoefficients = new double[4];
    private final float[] mFrame = new float[FRAME];
    private int mFramePointer;
    private char mCandidate;
    private int mCandidateFrames;
    private boolean mCounted;
    private final StringBuilder mSequence = new StringBuilder();
    private int mFramesSinceDigit;

    /**
     * Constructs an instance
     * @param confidenceCount of digits for a 95% score
     */
    public DTMFCandidate(double confidenceCount)
    {
        super("DTMF", CandidateGroup.SIGNALING, confidenceCount, null);

        for(int x = 0; x < 4; x++)
        {
            mLowCoefficients[x] = 2.0 * Math.cos(2.0 * Math.PI * LOW[x] / SAMPLE_RATE);
            mHighCoefficients[x] = 2.0 * Math.cos(2.0 * Math.PI * HIGH[x] / SAMPLE_RATE);
        }
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mFramePointer = 0;
        mSequence.setLength(0);
    }

    @Override
    public void stop()
    {
        endSequence();
    }

    @Override
    protected void processAudio(float[] audio)
    {
        for(float sample: audio)
        {
            mFrame[mFramePointer++] = sample;

            if(mFramePointer == FRAME)
            {
                mFramePointer = 0;
                processFrame();
            }
        }
    }

    private void processFrame()
    {
        double energy = 0.0;

        for(float sample: mFrame)
        {
            energy += sample * sample;
        }

        char digit = 0;

        if(energy > 0)
        {
            double[] low = new double[4];
            double[] high = new double[4];

            for(int x = 0; x < 4; x++)
            {
                low[x] = goertzel(mLowCoefficients[x]);
                high[x] = goertzel(mHighCoefficients[x]);
            }

            int lowBest = strongest(low);
            int highBest = strongest(high);

            //Goertzel power of a full scale tone is (N/2)^2 per unit amplitude squared: the frame energy is N/2 per unit
            double toneEnergy = (low[lowBest] + high[highBest]) * 2.0 / FRAME;
            double twist = high[highBest] / low[lowBest];

            if(stands(low, lowBest) && stands(high, highBest) && toneEnergy >= energy * ENERGY_SHARE &&
                twist >= 0.158 && twist <= 2.51)
            {
                digit = DIGITS[lowBest][highBest];
            }
        }

        if(digit != 0 && digit == mCandidate)
        {
            mCandidateFrames++;

            if(mCandidateFrames >= 2 && !mCounted)
            {
                mCounted = true;
                mSequence.append(digit);
                receiveEvidence(null, null);
            }

            mFramesSinceDigit = 0;
        }
        else
        {
            mCandidate = digit;
            mCandidateFrames = digit != 0 ? 1 : 0;
            mCounted = false;

            if(digit == 0 && ++mFramesSinceDigit > SEQUENCE_GAP_FRAMES)
            {
                endSequence();
            }
        }
    }

    /**
     * Ends the current digit sequence, adding it to the details
     */
    private void endSequence()
    {
        if(!mSequence.isEmpty())
        {
            getDetails().add("Digits", mSequence.toString());
            mSequence.setLength(0);
        }
    }

    /**
     * Goertzel power of the frame at the frequency of the coefficient
     */
    private double goertzel(double coefficient)
    {
        double s1 = 0.0;
        double s2 = 0.0;

        for(float sample: mFrame)
        {
            double s0 = sample + coefficient * s1 - s2;
            s2 = s1;
            s1 = s0;
        }

        return s1 * s1 + s2 * s2 - coefficient * s1 * s2;
    }

    private static int strongest(double[] powers)
    {
        int best = 0;

        for(int x = 1; x < powers.length; x++)
        {
            if(powers[x] > powers[best])
            {
                best = x;
            }
        }

        return best;
    }

    /**
     * Indicates if the tone stands above the others of its group
     */
    private static boolean stands(double[] powers, int best)
    {
        for(int x = 0; x < powers.length; x++)
        {
            if(x != best && powers[x] * GROUP_RATIO > powers[best])
            {
                return false;
            }
        }

        return true;
    }
}
