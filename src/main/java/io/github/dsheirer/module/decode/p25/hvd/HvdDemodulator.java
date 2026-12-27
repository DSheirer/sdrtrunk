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

/** Shared symbol clock and differential detector for the analyzer and the streaming decoder. */
public class HvdDemodulator
{
    public static final int BAUD = 9600;
    public static final int PHASES = 4;
    public static final long SYNC_WORD = 0x5575F5FF77FFL;
    public static final int SYNC = 24;
    public static final int BLOCK = 138;
    public static final int SLOTS = 4;
    public static final int FRAME = SYNC + SLOTS * BLOCK;

    private final double[] mLastI = new double[PHASES];
    private final double[] mLastQ = new double[PHASES];
    private final double mStep;
    private final Listener mListener;
    private double mNext = 1;
    private double mPreviousI;
    private double mPreviousQ;
    private int mPhase;

    public HvdDemodulator(double sampleRate, Listener listener)
    {
        if(!Double.isFinite(sampleRate) || sampleRate < 2 * BAUD)
        {
            throw new IllegalArgumentException("Insufficient sample rate for P25 HVD");
        }
        mStep = sampleRate / (PHASES * BAUD);
        mListener = listener;
    }

    /** Interpolate continuously across buffer boundaries, then compare samples one symbol apart. */
    public void process(float[] inPhase, float[] quadrature)
    {
        for(int x = 0; x < inPhase.length; x++)
        {
            while(mNext <= 1)
            {
                double i = mPreviousI + mNext * (inPhase[x] - mPreviousI);
                double q = mPreviousQ + mNext * (quadrature[x] - mPreviousQ);
                mListener.receive(i * mLastI[mPhase] + q * mLastQ[mPhase],
                    q * mLastI[mPhase] - i * mLastQ[mPhase]);
                mLastI[mPhase] = i;
                mLastQ[mPhase] = q;
                mPhase = (mPhase + 1) % PHASES;
                mNext += mStep;
            }
            mNext--;
            mPreviousI = inPhase[x];
            mPreviousQ = quadrature[x];
        }
    }

    @FunctionalInterface
    public interface Listener
    {
        void receive(double i, double q);
    }
}
