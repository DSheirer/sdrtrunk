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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * 9600 baud 2FSK demodulator.  The transmissions are short bursts without a long training sequence, so there's no symbol
 * timing recovery.  Instead, it makes a symbol decision at each of several clock phases per symbol period, and the
 * message framer finds the phases that produce valid frames.
 */
class DgpsDemodulator
{
    static final double SYMBOL_RATE = 9600.0;
    /**
     * Symbol decisions for each symbol period
     */
    static final int PHASES = 8;
    /* Frequency deviation of a symbol, in Hertz, as measured */
    private static final double DEVIATION = 3000.0;
    private static final int MINIMUM_SAMPLES_PER_SYMBOL = 3;

    /**
     * Receives the soft symbols, cycling through the clock phases
     */
    interface SymbolListener
    {
        /**
         * @param symbol nominally +/- 1.0, positive for a positive frequency deviation
         */
        void receive(float symbol);
    }

    private final SymbolListener mListener;
    private final double mSampleRate;
    private final double[] mWindow;
    private final double mOffsetGain;
    private final double mSymbolGain;
    private int mPointer;
    private double mClock;
    private double mPreviousI;
    private double mPreviousQ;
    private double mOffset;

    /**
     * Constructs an instance
     * @param sampleRate of the complex samples
     * @param listener for the soft symbols
     */
    DgpsDemodulator(double sampleRate, SymbolListener listener)
    {
        int length = (int)Math.round(sampleRate / SYMBOL_RATE);

        if(length < MINIMUM_SAMPLES_PER_SYMBOL)
        {
            throw new IllegalArgumentException("Insufficient samples per symbol at sample rate [" + sampleRate + "]");
        }

        mSampleRate = sampleRate;
        mListener = listener;
        mWindow = new double[length];
        mOffsetGain = 1.0 / (32 * length);
        mSymbolGain = sampleRate / (2.0 * Math.PI * DEVIATION);
    }

    /**
     * Demodulates the samples
     */
    void process(ComplexSamples samples)
    {
        for(int x = 0; x < samples.i().length; x++)
        {
            double i = samples.i()[x];
            double q = samples.q()[x];

            //Discriminate at the input rate to preserve the symbol bandwidth, and remove the carrier offset
            double angle = Math.atan2(q * mPreviousI - i * mPreviousQ, i * mPreviousI + q * mPreviousQ);
            mPreviousI = i;
            mPreviousQ = q;
            mOffset += (angle - mOffset) * mOffsetGain;
            mWindow[mPointer] = angle - mOffset;
            mPointer = (mPointer + 1) % mWindow.length;
            mClock += SYMBOL_RATE * PHASES;

            if(mClock >= mSampleRate)
            {
                float symbol = (float)(getSymbol() * mSymbolGain);

                while(mClock >= mSampleRate)
                {
                    mClock -= mSampleRate;
                    mListener.receive(symbol);
                }
            }
        }
    }

    /**
     * The Gaussian transmit filter already spreads each symbol into its neighbors. At 25 kHz a full three-sample average
     * can erase an isolated symbol, so apply mild peaking at this rate. At higher rates integrate only the central
     * portion of the symbol.
     * @return average phase change per sample, in radians
     */
    private double getSymbol()
    {
        if(mWindow.length == 3)
        {
            double center = mWindow[(mPointer + 1) % 3];
            return 1.6 * center - 0.3 * (mWindow[mPointer] + mWindow[(mPointer + 2) % 3]);
        }

        int margin = mWindow.length / 4;
        double sum = 0;

        for(int x = margin; x < mWindow.length - margin; x++)
        {
            sum += mWindow[(mPointer + x) % mWindow.length];
        }

        return sum / (mWindow.length - 2 * margin);
    }
}
