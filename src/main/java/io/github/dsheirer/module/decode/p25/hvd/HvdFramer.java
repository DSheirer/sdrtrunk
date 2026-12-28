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

package io.github.dsheirer.module.decode.p25.hvd;

import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.FRAME;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.PHASES;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.SYNC;
import static io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator.SYNC_WORD;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;

/**
 * Search for the 48-bit P25 sync at four timing phases. The observed HVD format has four consecutive
 * 138-dibit slots after sync. Only timing and carrier estimation use history, never the slot decisions.
 *
 * Also provides every symbol, in order, for recording and display. Symbols between frames use the timing and carrier of
 * the previous sync, and lag by slightly more than a sync length so that each sync can be provided with its own timing.
 */
public class HvdFramer
{
    /** Samples in a frame, at four samples per symbol. */
    public static final int LENGTH = FRAME * PHASES;
    /** Frames that can be missed before a fresh strong sync is needed. */
    static final int TRACKED_FRAMES = 6;
    private static final int LAG = (SYNC + 2) * PHASES;
    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};
    private final Listener<IMessage> mMessages;
    private final SyncListener mSyncListener;
    private final SymbolListener mSymbolListener;
    private final HvdSlotAssembler mAssembler;
    private final Correlator mCurrent = new Correlator();
    private final Correlator mAverage = new Correlator();
    private long mPosition;
    private long mNextSymbol = 1;
    private long mLastSync;
    private long mPeak;
    private int mSearch;
    private double mBest;
    private double mPeakReal;
    private double mPeakImag;
    private double mCos = 1;
    private double mSin;
    private long mTimestamp;
    private int mSamples;

    /**
     * Constructs an instance
     * @param messages listener for slot and sync loss messages
     * @param syncListener for each frame sync
     * @param symbolListener for every symbol, or null
     */
    public HvdFramer(Listener<IMessage> messages, SyncListener syncListener, SymbolListener symbolListener)
    {
        mMessages = messages;
        mSyncListener = syncListener;
        mSymbolListener = symbolListener;
        mAssembler = new HvdSlotAssembler(messages);
    }

    void setTimestamp(long timestamp)
    {
        mTimestamp = timestamp;
        mSamples = 0;
    }

    private long getTimestamp()
    {
        return mTimestamp + 1000L * mSamples / (HvdDemodulator.BAUD * PHASES);
    }

    /** Processes the next differentially demodulated sample, at four samples per symbol. */
    public void receive(double i, double q)
    {
        mSamples++;
        mPosition++;
        int index = (int)(mPosition % LENGTH);
        mCurrent.mI[index] = i;
        mCurrent.mQ[index] = q;
        //Accumulate corresponding positions 60 ms apart to recover weak syncs on continuous carriers.
        mAverage.mI[index] += 0.10 * (i - mAverage.mI[index]);
        mAverage.mQ[index] += 0.10 * (q - mAverage.mQ[index]);

        if(mAssembler.isActive())
        {
            if(mPosition == mNextSymbol)
            {
                mAssembler.receive(nextSymbol(), getTimestamp());
            }
            return;
        }

        while(mNextSymbol + LAG <= mPosition)
        {
            nextSymbol();
        }

        //After acquisition, allow weaker sync evidence only within half a symbol of the predicted
        //60 ms boundary. Expire tracking after missed frames and require a fresh strong match.
        long distance = (mPosition - mLastSync) % LENGTH;
        boolean predicted = isTracking() && Math.min(distance, LENGTH - distance) <= PHASES / 2;
        mCurrent.correlate(index);
        if(mCurrent.mScore >= 0.86)
        {
            consider(mCurrent);
        }
        else if(mCurrent.mScore >= 0.22)
        {
            mAverage.correlate(index);
            //Require supporting evidence in this frame too, so stale sync history cannot clock out silence.
            if(mAverage.mScore >= (predicted ? 0.72 : 0.82) && mCurrent.projection(mAverage) >= 0.22)
            {
                consider(mAverage);
            }
        }

        if(mSearch > 0 && --mSearch == 0)
        {
            synchronize();
        }
    }

    private boolean isTracking()
    {
        return mLastSync > 0 && mPosition - mLastSync <= (long)TRACKED_FRAMES * LENGTH;
    }

    /** Pick the strongest alignment within a symbol. */
    private void consider(Correlator match)
    {
        if(match.mScore > mBest)
        {
            if(mSearch == 0)
            {
                mSearch = PHASES;
            }
            mPeak = mPosition;
            mBest = match.mScore;
            mPeakReal = match.mReal;
            mPeakImag = match.mImag;
        }
    }

    /** Starts a frame at the strongest alignment, which ended up to three samples ago. */
    private void synchronize()
    {
        mBest = 0;
        long syncStart = mPeak - (SYNC - 1) * PHASES;

        //Finish the preceding symbols with their own timing and carrier.
        while(mNextSymbol + PHASES / 2 <= syncStart)
        {
            nextSymbol();
        }

        long missed = isTracking() ? Math.round((double)(mPeak - mLastSync) / PHASES) - FRAME : 0;

        if(missed > 1)
        {
            mMessages.receive(new SyncLossMessage(getTimestamp(), (int)(2 * missed), Protocol.P25_HVD));
        }

        mCos = mPeakReal;
        mSin = mPeakImag;
        mLastSync = mPeak;
        mNextSymbol = syncStart;
        int errors = 0;

        for(int x = SYNC - 1; x >= 0; x--)
        {
            errors += Integer.bitCount(nextSymbol() ^ (int)(SYNC_WORD >> (2 * x) & 3));
        }

        mSyncListener.sync(mPeak, (float)Math.atan2(mSin, mCos));
        mAssembler.start(errors);
    }

    /**
     * Decides the next symbol, and provides it to the symbol listener.
     * @return dibit value
     */
    private int nextSymbol()
    {
        int index = (int)(mNextSymbol % LENGTH);
        mNextSymbol += PHASES;
        //Remove the common differential phase offset estimated from sync. +45,+135,-135,-45 => 0,1,3,2.
        double i = mCurrent.mI[index] * mCos + mCurrent.mQ[index] * mSin;
        double q = mCurrent.mQ[index] * mCos - mCurrent.mI[index] * mSin;
        int dibit = (q < 0 ? 2 : 0) | (i < 0 ? 1 : 0);

        if(mSymbolListener != null)
        {
            mSymbolListener.receive(DIBITS[dibit], (float)Math.atan2(q, i));
        }

        return dibit;
    }

    /** Provides the symbols that are lagging, at the end of the signal. */
    void flush()
    {
        while(mNextSymbol <= mPosition)
        {
            nextSymbol();
        }
    }

    /** Listener for frame syncs. */
    @FunctionalInterface
    public interface SyncListener
    {
        /**
         * Frame sync detected
         * @param position of the last sync symbol, in samples at four per symbol from the start of the signal
         * @param phaseOffset radians per symbol of carrier offset
         */
        void sync(long position, float phaseOffset);
    }

    /** Listener for symbols. */
    @FunctionalInterface
    public interface SymbolListener
    {
        /**
         * Next symbol
         * @param dibit decision
         * @param phase of the symbol in radians, with the carrier offset removed
         */
        void receive(Dibit dibit, float phase);
    }

    private static class Correlator
    {
        private final double[] mI = new double[LENGTH];
        private final double[] mQ = new double[LENGTH];
        private double mReal;
        private double mImag;
        private double mScore;
        private double mNorm;

        void correlate(int end)
        {
            double real = 0;
            double imag = 0;
            double energy = 0;
            for(int x = 0; x < SYNC; x++)
            {
                int index = (end + LENGTH - x * PHASES) % LENGTH;
                //Sync dibits 01 and 11 have differential phases +135 and -135 degrees.
                int sign = (SYNC_WORD & (2L << (2 * x))) == 0 ? 1 : -1;
                double i = mI[index];
                double q = mQ[index];
                real += -i + sign * q;
                imag += -q - sign * i;
                energy += i * i + q * q;
            }
            mReal = real;
            mImag = imag;
            mNorm = Math.sqrt(2 * SYNC * energy);
            mScore = real > 0 ? Math.sqrt(real * real + imag * imag) / mNorm : 0;
        }

        double projection(Correlator reference)
        {
            return (mReal * reference.mReal + mImag * reference.mImag) /
                (mNorm * reference.mScore * reference.mNorm);
        }
    }
}
