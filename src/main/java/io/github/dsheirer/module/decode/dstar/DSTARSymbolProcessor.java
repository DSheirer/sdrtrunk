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

package io.github.dsheirer.module.decode.dstar;

/**
 * Recovers the D-STAR bits from FM demodulated samples that are averaged over a symbol period:
 * <ul>
 *     <li>Fractional symbol timing: each symbol is interpolated between the samples either side of the symbol instant,
 *     and a Gardner timing error detector adjusts the symbol instant.</li>
 *     <li>Decision directed level tracking: the mean positive and mean negative symbol levels give the center, which is
 *     the carrier offset, and the amplitude that each symbol is normalized to.</li>
 *     <li>Soft sync detection while the framer isn't synchronized: the correlation of the symbols with each sync
 *     pattern doesn't depend on the center or the amplitude, so it detects a sync before the level tracking has settled
 *     on a new transmission, and then sets the levels from the sync symbols.</li>
 * </ul>
 */
public class DSTARSymbolProcessor
{
    /**
     * Nominal GMSK frequency deviation: one quarter of the bit rate.
     */
    private static final double NOMINAL_DEVIATION = DecodeConfigDSTAR.SYMBOL_RATE / 4.0;
    private static final double TIMING_GAIN = 0.05;
    private static final float TIMING_ERROR_LIMIT = 1.0f;
    private static final float LEVEL_GAIN = 0.02f;

    /**
     * Symbols of the same polarity in a row after which the other polarity's level is moved toward this one's.  The
     * scrambled data doesn't have runs this long, but a carrier offset larger than the symbol levels does.
     */
    private static final int MAXIMUM_RUN_LENGTH = 32;

    /**
     * Minimum correlation coefficient, 0 to 1, for a soft sync detection.
     */
    private static final float SYNC_CORRELATION_THRESHOLD = 0.85f;

    /**
     * Range of symbol amplitudes for a soft sync detection, relative to the nominal deviation.
     */
    private static final float SYNC_MINIMUM_AMPLITUDE = 0.25f;
    private static final float SYNC_MAXIMUM_AMPLITUDE = 2.0f;
    private static final int SYNC_LENGTH = DSTARSyncPattern.LENGTH;
    private static final DSTARSyncPattern[] SYNC_PATTERNS = DSTARSyncPattern.values();
    private static final float[][] SYNC_SYMBOLS = new float[SYNC_PATTERNS.length][SYNC_LENGTH];
    private static final float[] SYNC_MEANS = new float[SYNC_PATTERNS.length];

    static
    {
        for(int pattern = 0; pattern < SYNC_PATTERNS.length; pattern++)
        {
            for(int x = 0; x < SYNC_LENGTH; x++)
            {
                boolean bit = ((SYNC_PATTERNS[pattern].getPattern() >> (SYNC_LENGTH - 1 - x)) & 1) == 1;
                SYNC_SYMBOLS[pattern][x] = bit ? 1.0f : -1.0f;
                SYNC_MEANS[pattern] += SYNC_SYMBOLS[pattern][x] / SYNC_LENGTH;
            }
        }
    }

    /**
     * Length of the sample history for interpolating the symbol and half symbol samples.  A power of 2.
     */
    private static final int HISTORY_LENGTH = 64;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;

    private final DSTARDecoder mDecoder;
    private final DSTARMessageFramer mMessageFramer;
    private final float[] mHistory = new float[HISTORY_LENGTH];
    private final float[] mSyncSamples = new float[SYNC_LENGTH];
    private int mSyncPointer;
    private double mSamplesPerSymbol;
    private float mNominalLevel;
    private long mSampleIndex;
    private double mSymbolInstant;
    private float mPreviousSymbol;
    private float mPositiveLevel;
    private float mNegativeLevel;
    private int mRunLength;
    private boolean mRunPositive;

    /**
     * Constructs an instance
     * @param decoder to receive the symbols and the carrier offset measurements
     * @param messageFramer to receive the bits and sync detections
     */
    public DSTARSymbolProcessor(DSTARDecoder decoder, DSTARMessageFramer messageFramer)
    {
        mDecoder = decoder;
        mMessageFramer = messageFramer;
    }

    /**
     * Sets the sample rate of the demodulated samples, which are in radians per sample.
     * @param sampleRate in Hertz
     */
    public void setSampleRate(double sampleRate)
    {
        mSamplesPerSymbol = sampleRate / DecodeConfigDSTAR.SYMBOL_RATE;
        mNominalLevel = (float)(2.0 * Math.PI * NOMINAL_DEVIATION / sampleRate);
        mSampleIndex = -1;
        mSymbolInstant = mSamplesPerSymbol;
        mPreviousSymbol = 0;
        resetLevels();
    }

    /**
     * Discards the measured symbol levels and carrier offset, for example when the source frequency changes.
     */
    public void resetLevels()
    {
        mPositiveLevel = mNominalLevel;
        mNegativeLevel = -mNominalLevel;
        mRunLength = 0;
    }

    /**
     * Processes demodulated samples
     * @param samples averaged over a symbol period
     */
    public void process(float[] samples)
    {
        for(float sample : samples)
        {
            mSampleIndex++;
            mHistory[(int)(mSampleIndex & HISTORY_MASK)] = sample;

            //Linear interpolation between the samples either side of the symbol instant needs the sample after it
            while(mSymbolInstant <= mSampleIndex - 1)
            {
                symbol();
            }
        }
    }

    /**
     * Recovers the symbol at the current symbol instant and advances the symbol instant by one symbol period, plus the
     * timing correction.
     */
    private void symbol()
    {
        float sample = interpolate(mSymbolInstant);
        float halfSymbolSample = interpolate(mSymbolInstant - mSamplesPerSymbol / 2.0);
        float center = getCenter();
        float amplitude = Math.max((mPositiveLevel - mNegativeLevel) / 2.0f, mNominalLevel * 0.01f);
        float symbol = (sample - center) / amplitude;
        float halfSymbol = (halfSymbolSample - center) / amplitude;

        updateLevels(sample, symbol >= 0);

        //Gardner timing error: the half symbol sample between two symbols of opposite polarity is zero when the symbols
        //are sampled at the symbol center.  A positive error means the symbols are sampled late.
        float error = Math.clamp(halfSymbol * (mPreviousSymbol - symbol) / 2.0f, -TIMING_ERROR_LIMIT,
            TIMING_ERROR_LIMIT);
        mPreviousSymbol = symbol;
        mSymbolInstant += mSamplesPerSymbol * (1.0 + TIMING_GAIN * error);

        mSyncSamples[mSyncPointer] = sample;
        mSyncPointer = (mSyncPointer + 1) % SYNC_LENGTH;

        mDecoder.symbol(symbol);

        if(mMessageFramer.process(symbol >= 0, symbol))
        {
            //Valid sync or header: the correction that removes the carrier offset has the opposite sign to the offset
            mDecoder.processPLLError(-getCenter());
        }

        if(!mMessageFramer.isSynchronized())
        {
            detectSync();
        }
    }

    /**
     * Correlates the most recent symbols with each sync pattern.  On detection, sets the symbol levels from the sync
     * symbols and notifies the framer.
     */
    private void detectSync()
    {
        float mean = 0;

        for(float sample : mSyncSamples)
        {
            mean += sample;
        }

        mean /= SYNC_LENGTH;
        float energy = 0;

        for(float sample : mSyncSamples)
        {
            energy += (sample - mean) * (sample - mean);
        }

        for(int pattern = 0; pattern < SYNC_PATTERNS.length; pattern++)
        {
            float[] symbols = SYNC_SYMBOLS[pattern];
            float covariance = 0;

            for(int x = 0; x < SYNC_LENGTH; x++)
            {
                covariance += (mSyncSamples[(mSyncPointer + x) % SYNC_LENGTH] - mean) * symbols[x];
            }

            float patternEnergy = SYNC_LENGTH * (1.0f - SYNC_MEANS[pattern] * SYNC_MEANS[pattern]);
            float amplitude = Math.abs(covariance / patternEnergy);

            if(covariance * covariance >= SYNC_CORRELATION_THRESHOLD * SYNC_CORRELATION_THRESHOLD * energy *
                patternEnergy && amplitude >= SYNC_MINIMUM_AMPLITUDE * mNominalLevel &&
                amplitude <= SYNC_MAXIMUM_AMPLITUDE * mNominalLevel)
            {
                float center = mean - covariance / patternEnergy * SYNC_MEANS[pattern];
                mPositiveLevel = center + amplitude;
                mNegativeLevel = center - amplitude;
                mMessageFramer.syncDetected(SYNC_PATTERNS[pattern], covariance < 0);
                return;
            }
        }
    }

    /**
     * Updates the level of the symbol's polarity with the symbol sample.
     */
    private void updateLevels(float sample, boolean positive)
    {
        mRunLength = positive == mRunPositive ? mRunLength + 1 : 1;
        mRunPositive = positive;
        boolean longRun = mRunLength > MAXIMUM_RUN_LENGTH;

        if(positive || longRun)
        {
            mPositiveLevel += (sample - mPositiveLevel) * LEVEL_GAIN;
        }

        if(!positive || longRun)
        {
            mNegativeLevel += (sample - mNegativeLevel) * LEVEL_GAIN;
        }
    }

    /**
     * Interpolates the demodulated sample at a fractional sample index.
     */
    private float interpolate(double index)
    {
        long integral = (long)Math.floor(index);
        float mu = (float)(index - integral);
        float first = mHistory[(int)(integral & HISTORY_MASK)];
        float second = mHistory[(int)((integral + 1) & HISTORY_MASK)];
        return first + (second - first) * mu;
    }

    /**
     * Center between the positive and negative symbol levels: the carrier offset in radians per sample.
     */
    private float getCenter()
    {
        return (mPositiveLevel + mNegativeLevel) / 2.0f;
    }
}
