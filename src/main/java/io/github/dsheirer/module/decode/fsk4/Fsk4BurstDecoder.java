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

package io.github.dsheirer.module.decode.fsk4;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;

/**
 * Receiver for the observed 9600 baud four-level bursts. Synchronize on outer-tone training followed
 * by the distinct inner/outer tone sequence. Verify the recurring 50-symbol structure independently.
 * The application protocol and payload encoding are unknown.
 */
public class Fsk4BurstDecoder extends Decoder implements IComplexSamplesListener, ISourceEventListener
{
    public static final int BAUD = 9600;
    private static final int PHASES = 4;
    private static final int TRAINING = 60;
    private static final int[] SYNC = {1,3,-1,-3,1,3,-1,3,-3,3,-1,1,-1,1,-3,-1,1,-3,3,3};
    private static final int HEADER = TRAINING + SYNC.length;
    private static final int MAX_BLOCKS = 128;
    private static final int BLOCK = Fsk4BurstMessage.SYMBOLS;
    private static final int MAX_SYMBOLS = MAX_BLOCKS * BLOCK;
    private final Listener<ComplexSamples> mSamples = this::receive;
    private final Listener<SourceEvent> mSourceListener = event -> {
        if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
        {
            setSampleRate(event.getValue().doubleValue());
        }
    };
    private final double[][] mHistory = new double[PHASES][HEADER];
    private final long[] mSigns = new long[PHASES];
    private final double[] mPower = new double[MAX_BLOCKS];
    private final BinaryMessage mLevels = new BinaryMessage(MAX_SYMBOLS * 2);
    private double mRate;
    private double mClock;
    private double[] mI;
    private double[] mQ;
    private int mPointer;
    private long mTick;
    private long mPeakTick;
    private long mTimestamp;
    private double mBest;
    private int mPolarity;
    private double mOffset;
    private double mEnergy;

    public void setSampleRate(double rate)
    {
        if(rate < BAUD * 2.5)
        {
            throw new IllegalArgumentException("Insufficient samples for 9600 baud 4FSK");
        }
        mRate = rate;
        reset();
    }

    @Override
    public void reset()
    {
        int length = 2 * (int)Math.round(0.4 * mRate / BAUD);
        mI = new double[length];
        mQ = new double[length];
        mPointer = 0;
        mClock = 0;
        mTick = 0;
        mBest = 0;
    }

    private void receive(ComplexSamples samples)
    {
        if(!isRunning() || mRate == 0)
        {
            return;
        }
        for(int i = 0; i < samples.i().length; i++)
        {
            mI[mPointer] = samples.i()[i];
            mQ[mPointer] = samples.q()[i];
            mPointer = (mPointer + 1) % mI.length;
            mClock += BAUD * PHASES;
            if(mClock >= mRate)
            {
                //Phase difference between adjacent short I/Q averages reduces discriminator noise.
                int half = mI.length / 2;
                double ai = 0, aq = 0, bi = 0, bq = 0;
                for(int j = 0; j < half; j++)
                {
                    int a = (mPointer + j) % mI.length;
                    int b = (a + half) % mI.length;
                    ai += mI[a];
                    aq += mQ[a];
                    bi += mI[b];
                    bq += mQ[b];
                }
                double hz = Math.atan2(bq * ai - bi * aq, ai * bi + aq * bq) * mRate / (2 * Math.PI * half);
                double power = ai * ai + aq * aq + bi * bi + bq * bq;
                while(mClock >= mRate)
                {
                    mClock -= mRate;
                    sample(Math.clamp(hz, -6400, 6400), power, samples.timestamp(), i);
                    mTick++;
                }
            }
        }
    }

    private void sample(double hz, double power, long timestamp, int sampleIndex)
    {
        if(mBest == 0 || mTick - mPeakTick < PHASES)
        {
            int phase = (int)(mTick % PHASES);
            int index = (int)((mTick / PHASES) % HEADER);
            mHistory[phase][index] = hz;
            mSigns[phase] = (mSigns[phase] << 1) | (hz > 0 ? 1 : 0);
            //Quick sign check on the 40 alternating training symbols preceding four negative symbols.
            int errors = Long.bitCount(((mSigns[phase] >>> 24) ^ 0x3333333333L) & 0xFFFFFFFFFFL);
            if(mTick >= (HEADER - 1) * PHASES && (errors <= 9 || errors >= 31))
            {
                correlate(mHistory[phase], (index + 1) % HEADER, timestamp, sampleIndex);
            }
        }
        else if((mTick - mPeakTick) % PHASES == 0)
        {
            int symbol = (int)((mTick - mPeakTick) / PHASES) - 1;
            double deviation = (hz - mOffset) * mPolarity;
            int level = deviation < -3200 ? 0 : deviation < 0 ? 1 : deviation < 3200 ? 2 : 3;
            mLevels.load(symbol * 2, 2, level);
            mEnergy += power;
            if((symbol + 1) % BLOCK == 0)
            {
                int count = (symbol + 1) / BLOCK;
                mPower[count - 1] = mEnergy;
                mEnergy = 0;
                if(count >= 5)
                {
                    //Three quiet blocks after two active ones. The short alternating tail can
                    //occupy the beginning of the first quiet block.
                    double active = mPower[count - 5] + mPower[count - 4];
                    double quiet = mPower[count - 2] + mPower[count - 1];
                    if(active > 2.4 * quiet && mPower[count - 3] < 0.35 * active)
                    {
                        finish(count - 3);
                    }
                }
                if(count == MAX_BLOCKS)
                {
                    mBest = 0;
                }
            }
        }
    }

    private void correlate(double[] history, int start, long timestamp, int sampleIndex)
    {
        double dot = 0, energy = 0, mean = 0;
        for(int i = 0; i < TRAINING; i++)
        {
            double sample = history[(start + i) % HEADER];
            dot += i < 56 && i % 4 >= 2 ? sample : -sample;
            energy += sample * sample;
            if(i < 56)
            {
                mean += sample;
            }
        }
        double training = dot / Math.sqrt(TRAINING * energy);
        if(Math.abs(training) < 0.68 || Math.abs(dot) < TRAINING * 2200)
        {
            return;
        }

        double sync = 0, norm = 0;
        energy = 0;
        for(int i = 0; i < SYNC.length; i++)
        {
            double sample = history[(start + TRAINING + i) % HEADER];
            sync += sample * SYNC[i];
            norm += SYNC[i] * SYNC[i];
            energy += sample * sample;
        }
        sync = Math.signum(training) * sync / Math.sqrt(norm * energy);
        double score = Math.abs(training) + sync;
        if(sync >= 0.65 && score > mBest)
        {
            mBest = score;
            mPeakTick = mTick;
            mTimestamp = timestamp + Math.round(1000.0 * (sampleIndex / mRate - (HEADER - 1.0) / BAUD));
            mPolarity = training > 0 ? 1 : -1;
            mOffset = mean / 56;
            mEnergy = 0;
        }
    }

    private void finish(int blocks)
    {
        mBest = 0;
        Fsk4BurstMessage message = new Fsk4BurstMessage(mLevels.getSubMessage(0, blocks * BLOCK * 2), mTimestamp);
        if(message.isValid())
        {
            getMessageListener().receive(message);
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.FSK4_9600;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return mSamples;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return mSourceListener;
    }
}
