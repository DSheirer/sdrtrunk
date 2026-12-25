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
package io.github.dsheirer.module.decode.opensky;

/**
 * OpenSky 4-level FSK demodulator.  Provides the instantaneous frequency, in Hertz, at eight samples per symbol.
 *
 * The air interface, as observed on the Dallas Area Rapid Transit (DART) system, is continuous 4-level FSK at 9600
 * symbols per second, with outer deviation of about 2.4 kHz and inner deviation of about 0.8 kHz.
 *
 * An FM discriminator at the channel sample rate is followed by a moving average over one symbol, as a matched
 * filter, and a linear interpolator that resamples the frequency to eight samples per symbol.
 */
public class OpenSkyDemodulator
{
    public static final int BAUD = 9600;
    public static final int SAMPLES_PER_SYMBOL = 8;
    private static final double TWO_PI = 2 * Math.PI;
    private final double mHertzPerRadian;
    private final double[] mAverage;
    private final double mStep;
    private final Listener mListener;
    private double mPreviousI = 1;
    private double mPreviousQ;
    private double mSum;
    private int mAverageIndex;
    private double mPreviousFrequency;
    private double mNext = 1;

    /**
     * Constructs an instance
     * @param sampleRate of the complex samples, at least twice the symbol rate
     * @param listener for the frequency samples
     */
    public OpenSkyDemodulator(double sampleRate, Listener listener)
    {
        if(!Double.isFinite(sampleRate) || sampleRate < 2 * BAUD)
        {
            throw new IllegalArgumentException("Insufficient sample rate for OpenSky: " + sampleRate);
        }

        mHertzPerRadian = sampleRate / TWO_PI;
        mAverage = new double[Math.max(1, (int)Math.round(sampleRate / BAUD))];
        mStep = sampleRate / (SAMPLES_PER_SYMBOL * BAUD);
        mListener = listener;
    }

    /**
     * Demodulates the samples
     * @param inPhase samples
     * @param quadrature samples
     */
    public void process(float[] inPhase, float[] quadrature)
    {
        for(int x = 0; x < inPhase.length; x++)
        {
            double i = inPhase[x];
            double q = quadrature[x];
            double frequency = Math.atan2(q * mPreviousI - i * mPreviousQ, i * mPreviousI + q * mPreviousQ) *
                mHertzPerRadian;
            mPreviousI = i;
            mPreviousQ = q;

            //Moving average matched filter
            mSum += frequency - mAverage[mAverageIndex];
            mAverage[mAverageIndex] = frequency;
            mAverageIndex = (mAverageIndex + 1) % mAverage.length;

            if(mAverageIndex == 0)
            {
                //Remove accumulated rounding error
                mSum = 0;
                for(double value : mAverage)
                {
                    mSum += value;
                }
            }

            double filtered = mSum / mAverage.length;

            //Interpolate continuously across buffer boundaries
            while(mNext <= 1)
            {
                mListener.receive(mPreviousFrequency + mNext * (filtered - mPreviousFrequency));
                mNext += mStep;
            }

            mNext--;
            mPreviousFrequency = filtered;
        }
    }

    /**
     * Listener for the demodulated frequency
     */
    @FunctionalInterface
    public interface Listener
    {
        /**
         * Next frequency sample
         * @param hertz instantaneous frequency
         */
        void receive(double hertz);
    }
}
