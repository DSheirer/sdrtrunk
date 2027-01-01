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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.sample.Listener;

import static io.github.dsheirer.module.decode.opensky.OpenSkyDemodulator.BAUD;
import static io.github.dsheirer.module.decode.opensky.OpenSkyDemodulator.SAMPLES_PER_SYMBOL;

/**
 * Finds the slot sync in the demodulated frequency, at eight samples per symbol, and decides the symbols.
 *
 * Each sync is correlated with the frequency levels of the fixed sync symbols, which measures the symbol timing, the
 * deviation and the carrier offset.  The slot's symbols are decided with these, so that each slot has its own timing
 * and levels.  Symbol decisions lag by slightly more than a sync span, so that each sync is decided with its own
 * timing.  Every symbol is provided, in order, for recording and display.
 */
public class OpenSkyFramer
{
    private static final int SPS = SAMPLES_PER_SYMBOL;
    /** Samples in a slot. */
    static final int LENGTH = Slot.LENGTH * SPS;
    /**
     * Symbols, from the start of the slot, over which the levels are measured at a sync: the first 35-symbol block.
     * Syncs are searched this much after the sync span, so that the whole level span has arrived.
     */
    private static final int LEVEL_SPAN = 35;
    private static final int DELAY = (LEVEL_SPAN - Slot.SYNC_SPAN) * SPS;
    private static final int LAG = (LEVEL_SPAN + 3) * SPS;
    /** Weight of each sync in the average of the pull of neighbouring symbols */
    private static final double PULL_AVERAGING = 0.1;
    /** Sync span samples, from the first to the last sync symbol. */
    private static final int SPAN = (Slot.SYNC_SPAN - 1) * SPS;
    /** Correlation and mismatched symbols for a sync anywhere. */
    private static final double SYNC_CORRELATION = 0.85;
    private static final int SYNC_ERRORS = 1;
    /** Correlation and mismatched symbols for a sync that starts where the previous slot ends. */
    private static final double PREDICTED_CORRELATION = 0.3;
    private static final int PREDICTED_ERRORS = 3;
    /** Default deviation, in Hertz per level, for decisions before the first sync. */
    private static final double DEFAULT_GAIN = 800;
    private static final double TEMPLATE_SUM;
    private static final double TEMPLATE_VARIANCE;

    static
    {
        double sum = 0;
        double squares = 0;

        //The sync of scene of incident mode has the same levels in another order, so these apply to both
        for(int level : Slot.SYNC_LEVELS)
        {
            sum += value(level);
            squares += value(level) * value(level);
        }

        TEMPLATE_SUM = sum;
        TEMPLATE_VARIANCE = squares - sum * sum / Slot.SYNC_LEVELS.length;
    }

    private final double[] mBuffer = new double[LENGTH];
    private final SlotAssembler mAssembler;
    private final SyncListener mSyncListener;
    private final SymbolListener mSymbolListener;
    private long mPosition;
    private long mNextSymbol = 1;
    private double mGain = DEFAULT_GAIN;
    private double mOffset;
    /** Pull of each neighbouring symbol, relative to the gain */
    private double mPull;
    private long mLastSync = -LENGTH;
    private long mLastStart = -LENGTH;
    private int mSearch;
    private final Sync mCandidate = new Sync();
    private final Sync mBest = new Sync();
    private long mTimestamp;
    private long mSamples;

    /**
     * Constructs an instance
     * @param messages listener for slot and sync loss messages
     * @param syncListener for each slot sync, or null
     * @param symbolListener for every symbol, or null
     */
    public OpenSkyFramer(Listener<IMessage> messages, SyncListener syncListener, SymbolListener symbolListener)
    {
        mAssembler = new SlotAssembler(messages);
        mSyncListener = syncListener;
        mSymbolListener = symbolListener;
    }

    /** Frequency level value: -3, -1, 1 or 3 for level 0 to 3. */
    private static double value(int level)
    {
        return 2 * level - 3;
    }

    /**
     * Sets the timestamp of the next buffer of frequency samples.
     * @param timestamp in milliseconds
     */
    public void setTimestamp(long timestamp)
    {
        //Buffers that are split into chunks have the same timestamp, so continue counting samples until it changes
        if(timestamp != mTimestamp)
        {
            mTimestamp = timestamp;
            mSamples = 0;
        }
    }

    private long getTimestamp()
    {
        return mTimestamp + 1000L * mSamples / (BAUD * SPS);
    }

    /**
     * Processes the next frequency sample.
     * @param hertz instantaneous frequency
     */
    public void receive(double hertz)
    {
        mSamples++;
        mPosition++;
        mBuffer[(int)(mPosition % LENGTH)] = hertz;

        while(mNextSymbol + LAG <= mPosition)
        {
            decide();
        }

        if(mPosition > SPAN + DELAY && correlate(mPosition - DELAY, mCandidate))
        {
            if(mCandidate.mCorrelation > mBest.mCorrelation)
            {
                if(mSearch == 0)
                {
                    //Pick the strongest alignment within a symbol
                    mSearch = SPS;
                }

                mBest.copy(mCandidate);
            }
        }

        if(mSearch > 0 && --mSearch == 0)
        {
            synchronize();
        }
    }

    /**
     * Correlates the sync symbols that end at the position.
     * @param end position of the last sync symbol
     * @param sync to update
     * @return true if it's a sync
     */
    private boolean correlate(long end, Sync sync)
    {
        long start = end - SPAN;

        //A sync this close to the previous sync is the same sync at a later alignment
        if(start - mLastSync < LENGTH / 2)
        {
            return false;
        }

        double sum = 0;
        double squares = 0;
        int count = Slot.SYNC_POSITIONS.length;

        for(int x = 0; x < count; x++)
        {
            double sample = mBuffer[(int)((start + (long)Slot.SYNC_POSITIONS[x] * SPS) % LENGTH)];
            sum += sample;
            squares += sample * sample;
        }

        int[] levels = null;
        double products = 0;

        for(int[] candidate : mAssembler.getSyncs())
        {
            double candidateProducts = 0;

            for(int x = 0; x < count; x++)
            {
                candidateProducts += mBuffer[(int)((start + (long)Slot.SYNC_POSITIONS[x] * SPS) % LENGTH)] *
                    value(candidate[x]);
            }

            if(levels == null || candidateProducts > products)
            {
                levels = candidate;
                products = candidateProducts;
            }
        }

        double covariance = products - TEMPLATE_SUM * sum / count;
        double variance = squares - sum * sum / count;
        double correlation = covariance > 0 && variance > 0 ?
            covariance / Math.sqrt(TEMPLATE_VARIANCE * variance) : 0;
        boolean predicted = false;

        if(mAssembler.isActive())
        {
            long distance = (start - mLastStart) % LENGTH;
            predicted = Math.min(distance, LENGTH - distance) <= SPS / 2;
        }

        if(correlation < (predicted ? PREDICTED_CORRELATION : SYNC_CORRELATION))
        {
            return false;
        }

        double gain = covariance / TEMPLATE_VARIANCE;
        double offset = (sum - gain * TEMPLATE_SUM) / count;
        int errors = countErrors(start, gain, offset, levels);

        if(predicted)
        {
            //A sync with symbol errors measures the levels poorly, and the previous slot's levels can fit better
            int previousErrors = countErrors(start, mGain, mOffset, levels);

            if(previousErrors < errors)
            {
                errors = previousErrors;
                gain = mGain;
                offset = mOffset;
            }
        }

        if(errors <= (predicted ? PREDICTED_ERRORS : SYNC_ERRORS))
        {
            sync.mStart = start;
            sync.mCorrelation = correlation;
            sync.mErrors = errors;
            refine(start, gain, offset, levels, sync);
            return true;
        }

        return false;
    }

    /**
     * Measures the levels again over the level span, with the symbols that aren't fixed decided from the first
     * measurement.  Each sample is pulled toward its neighbouring symbols, which makes a plain fit measure the gain too
     * low, and with it the offset wrong, since the sync levels don't average to zero.  So the fit models the pull:
     * sample = gain * (symbol + pull * (previous + next symbol)) + offset, over the symbols whose neighbours are known,
     * leaving out decisions close to a threshold.  The pull comes from the filtering, so it is measured at each sync
     * and averaged over syncs.
     * @param start position of the first sync symbol
     * @param gain from the fit over the fixed symbols
     * @param offset from the fit over the fixed symbols
     * @param levels of the fixed symbols
     * @param sync to update with the levels
     */
    private void refine(long start, double gain, double offset, int[] levels, Sync sync)
    {
        int span = LEVEL_SPAN;
        double[] samples = new double[span];
        double[] symbols = new double[span];
        boolean[] reliable = new boolean[span];
        int fixed = 0;

        for(int x = 0; x < span; x++)
        {
            samples[x] = mBuffer[(int)((start + (long)x * SPS) % LENGTH)];

            if(fixed < Slot.SYNC_POSITIONS.length && Slot.SYNC_POSITIONS[fixed] == x)
            {
                symbols[x] = value(levels[fixed++]);
                reliable[x] = true;
            }
            else
            {
                double normalized = (samples[x] - offset) / gain;
                symbols[x] = value(level(normalized));
                //A decision near a threshold may be wrong, which would pull the fit
                reliable[x] = Math.abs(normalized - symbols[x]) < 0.6;
            }
        }

        //Least squares over the regressors symbol, neighbours and 1, as a 3 x 4 augmented matrix
        double[][] m = new double[3][4];

        for(int x = 1; x < span - 1; x++)
        {
            if(!reliable[x])
            {
                continue;
            }

            double[] r = {symbols[x], symbols[x - 1] + symbols[x + 1], 1};

            for(int i = 0; i < 3; i++)
            {
                for(int j = 0; j < 3; j++)
                {
                    m[i][j] += r[i] * r[j];
                }

                m[i][3] += r[i] * samples[x];
            }
        }

        double[] solution = solve(m);

        //The pull comes from the filtering, so it's the same at every sync: average it, then fit only the gain and offset
        if(solution != null && solution[0] > 0)
        {
            mPull += PULL_AVERAGING * (solution[1] / solution[0] - mPull);
        }

        double sum = 0;
        double squares = 0;
        double products = 0;
        double samplesSum = 0;
        int count = 0;

        for(int x = 1; x < span - 1; x++)
        {
            if(reliable[x])
            {
                double template = symbols[x] + mPull * (symbols[x - 1] + symbols[x + 1]);
                sum += template;
                squares += template * template;
                products += template * samples[x];
                samplesSum += samples[x];
                count++;
            }
        }

        double variance = squares - sum * sum / count;
        double fitted = variance > 0 ? (products - sum * samplesSum / count) / variance : 0;

        if(fitted > 0)
        {
            sync.mGain = fitted;
            sync.mOffset = (samplesSum - fitted * sum) / count;
        }
        else
        {
            sync.mGain = gain;
            sync.mOffset = offset;
        }
    }

    /**
     * Solves a 3 x 3 linear system by Gauss-Jordan elimination.
     * @param m augmented matrix, changed
     * @return solution, or null if the system is singular
     */
    private static double[] solve(double[][] m)
    {
        for(int c = 0; c < 3; c++)
        {
            int pivot = c;

            for(int r = c + 1; r < 3; r++)
            {
                if(Math.abs(m[r][c]) > Math.abs(m[pivot][c]))
                {
                    pivot = r;
                }
            }

            if(Math.abs(m[pivot][c]) < 1e-9)
            {
                return null;
            }

            double[] row = m[pivot];
            m[pivot] = m[c];
            m[c] = row;

            for(int r = 0; r < 3; r++)
            {
                if(r != c)
                {
                    double factor = m[r][c] / m[c][c];

                    for(int k = c; k < 4; k++)
                    {
                        m[r][k] -= factor * m[c][k];
                    }
                }
            }
        }

        return new double[]{m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
    }

    /**
     * Counts the fixed sync symbols that don't match.
     * @param start position of the first sync symbol
     * @param gain in Hertz per level
     * @param offset in Hertz
     * @param levels of the fixed symbols
     * @return mismatched symbols
     */
    private int countErrors(long start, double gain, double offset, int[] levels)
    {
        int errors = 0;

        for(int x = 0; x < Slot.SYNC_POSITIONS.length; x++)
        {
            double sample = mBuffer[(int)((start + (long)Slot.SYNC_POSITIONS[x] * SPS) % LENGTH)];

            if(level((sample - offset) / gain) != levels[x])
            {
                errors++;
            }
        }

        return errors;
    }

    /** Starts a slot at the strongest sync alignment. */
    private void synchronize()
    {
        //Finish the preceding symbols with their own timing and levels
        while(mNextSymbol + SPS / 2 <= mBest.mStart)
        {
            decide();
        }

        mNextSymbol = mBest.mStart;
        mGain = mBest.mGain;
        mOffset = mBest.mOffset;
        mLastSync = mBest.mStart;
        mLastStart = mBest.mStart;
        mAssembler.start(mBest.mErrors, getTimestamp());
        mBest.mCorrelation = 0;

        if(mSyncListener != null)
        {
            mSyncListener.sync(mOffset);
        }
    }

    /**
     * Decides a symbol level from the normalized frequency.
     * @param value frequency, normalized to -3, -1, 1 and 3 for the four levels
     * @return level 0 to 3
     */
    private static int level(double value)
    {
        return value < -2 ? 0 : value < 0 ? 1 : value < 2 ? 2 : 3;
    }

    /** Decides the next symbol. */
    private void decide()
    {
        double value = (mBuffer[(int)(mNextSymbol % LENGTH)] - mOffset) / mGain;
        int level = level(value);
        mNextSymbol += SPS;

        if(mSymbolListener != null)
        {
            mSymbolListener.receive(level, value);
        }

        mAssembler.receive(level, getTimestamp());

        if(mAssembler.isActive() && mAssembler.getCount() == 0)
        {
            //The next slot starts where this slot ended, unless a sync replaces it
            mLastStart = mNextSymbol;
        }
    }

    /** Provides the symbols that are lagging, at the end of the signal. */
    public void flush()
    {
        while(mNextSymbol <= mPosition)
        {
            decide();
        }
    }

    /** Listener for slot syncs. */
    @FunctionalInterface
    public interface SyncListener
    {
        /**
         * Slot sync detected
         * @param carrierOffset measured, in Hertz
         */
        void sync(double carrierOffset);
    }

    /** Listener for symbols. */
    @FunctionalInterface
    public interface SymbolListener
    {
        /**
         * Next symbol
         * @param level decision, 0 to 3
         * @param value of the symbol, normalized to -3, -1, 1 and 3 for the four levels
         */
        void receive(int level, double value);
    }

    /** Sync measurement */
    private static class Sync
    {
        private long mStart;
        private double mCorrelation;
        private double mGain;
        private double mOffset;
        private int mErrors;

        void copy(Sync other)
        {
            mStart = other.mStart;
            mCorrelation = other.mCorrelation;
            mGain = other.mGain;
            mOffset = other.mOffset;
            mErrors = other.mErrors;
        }
    }
}
