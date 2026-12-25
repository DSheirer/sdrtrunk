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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Some baseband recordings have reversed spectral polarity. Look for two distinct exact P25 syncs
 * before conjugating samples for this decoder only. The decoder still has to validate messages.
 */
class P25PSKCandidate extends BasebandCandidate
{
    private static final int PHASES = 4;
    private final int mBaud;
    private final long mSync;
    private final long mMask;
    private final long mReverse;
    private final long[] mWords = new long[PHASES];
    private final float[] mI = new float[PHASES];
    private final float[] mQ = new float[PHASES];
    private double mStep;
    private double mNext;
    private long mPosition;
    private long mPrevious;
    private boolean mInverted;
    private boolean mLocked;

    P25PSKCandidate(String name, int baud, int bits, long sync, Supplier<Decoder> decoder,
                    BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        super(name, 20, decoder, extractor);
        mBaud = baud;
        mSync = sync;
        mMask = (1L << bits) - 1;
        mReverse = sync ^ (0xAAAAAAAAAAAAL & mMask);
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        super.startDecoder(sampleRate);
        mStep = sampleRate / (PHASES * mBaud);
        mNext = 0;
        mPosition = 0;
        mPrevious = 0;
        mLocked = false;
        mInverted = false;
        java.util.Arrays.fill(mWords, 0);
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        if(!mLocked && getScore() == 0)
        {
            checkPolarity(samples);
        }

        if(mLocked && mInverted)
        {
            float[] q = new float[samples.q().length];
            for(int x = 0; x < q.length; x++)
            {
                q[x] = -samples.q()[x];
            }
            samples = new ComplexSamples(samples.i(), q, samples.timestamp());
        }
        super.process(samples);
    }

    private void checkPolarity(ComplexSamples samples)
    {
        //Four parallel symbol timing hypotheses. The differential quadrant gives the two dibit bits.
        while(mNext < samples.i().length)
        {
            int index = (int)mNext;
            mNext += mStep;
            int phase = (int)(mPosition++ % PHASES);
            float i = samples.i()[index];
            float q = samples.q()[index];
            int dibit = (q * mI[phase] < i * mQ[phase] ? 2 : 0) |
                (i * mI[phase] + q * mQ[phase] < 0 ? 1 : 0);
            mI[phase] = i;
            mQ[phase] = q;
            long word = mWords[phase] = ((mWords[phase] << 2) | dibit) & mMask;
            if((word == mSync || word == mReverse) && mPosition - mPrevious >= PHASES)
            {
                boolean inverted = word == mReverse;
                if(mPrevious > 0 && inverted == mInverted && mPosition - mPrevious <= PHASES * mBaud)
                {
                    mLocked = true;
                    return;
                }
                mPrevious = mPosition;
                mInverted = inverted;
            }
        }
        mNext -= samples.i().length;
    }
}
