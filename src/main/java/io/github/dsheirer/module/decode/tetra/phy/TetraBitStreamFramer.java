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

package io.github.dsheirer.module.decode.tetra.phy;

import java.nio.ByteBuffer;

/**
 * Locates bursts in a demodulated (hard decision) bit stream, such as a .bits recording, and passes them to a burst
 * listener.  Bursts are found by their training sequences.  The recorded stream normally contains consecutive bursts,
 * so the following burst is expected immediately after the previous one.
 */
public class TetraBitStreamFramer
{
    //Training sequence bit errors allowed when searching, and when the burst is at the expected position
    private static final int SEARCH_SYNC_ERRORS = 4;
    private static final int SEARCH_NORMAL_ERRORS = 1;
    private static final int EXPECTED_SYNC_ERRORS = 8;
    private static final int EXPECTED_NORMAL_ERRORS = 4;
    private static final int SYNC_TRAINING_BIT = 214;

    private final ITetraBurstListener mBurstListener;
    private final TetraMode mMode;
    private final boolean[] mBuffer = new boolean[4096];
    private int mCount;
    private long mDiscardedBits;
    private long mPreviousBurstEnd = -1;
    private boolean mExpected;
    private long mStartTimestamp;

    public TetraBitStreamFramer(ITetraBurstListener burstListener, TetraMode mode)
    {
        mBurstListener = burstListener;
        mMode = mode;
    }

    /**
     * Timestamp that is applied to the first bit of the stream
     */
    public void setStartTimestamp(long timestamp)
    {
        mStartTimestamp = timestamp;
    }

    /**
     * Processes packed dibits, most significant bits first
     */
    public void receive(ByteBuffer buffer)
    {
        while(buffer.hasRemaining())
        {
            byte value = buffer.get();

            for(int x = 7; x >= 0; x--)
            {
                mBuffer[mCount++] = ((value >> x) & 1) == 1;
            }

            process(mMode.getBurstBitLength());
        }
    }

    /**
     * Processes any burst remaining at the end of the stream
     */
    public void flush()
    {
        process(mMode.getBurstBitLength());
    }

    private void process(int burstLength)
    {
        while(mCount >= burstLength)
        {
            TetraTrainingSequence type = match(mExpected ? EXPECTED_SYNC_ERRORS : SEARCH_SYNC_ERRORS,
                mExpected ? EXPECTED_NORMAL_ERRORS : SEARCH_NORMAL_ERRORS);

            if(type != null)
            {
                emit(type, burstLength);
                discard(burstLength);
                mExpected = true;
            }
            else
            {
                //Bursts are aligned to symbol (dibit) boundaries
                discard(2);
                mExpected = false;
            }
        }
    }

    private TetraTrainingSequence match(int syncErrors, int normalErrors)
    {
        if(errors(TetraTrainingSequence.SYNCHRONIZATION, SYNC_TRAINING_BIT) <= syncErrors)
        {
            return TetraTrainingSequence.SYNCHRONIZATION;
        }

        int position = mMode.getNormalTrainingSymbol() * 2;
        int errors1 = errors(TetraTrainingSequence.NORMAL_1, position);
        int errors2 = errors(TetraTrainingSequence.NORMAL_2, position);

        if(Math.min(errors1, errors2) <= normalErrors)
        {
            return errors1 <= errors2 ? TetraTrainingSequence.NORMAL_1 : TetraTrainingSequence.NORMAL_2;
        }

        return null;
    }

    private int errors(TetraTrainingSequence sequence, int position)
    {
        boolean[] bits = sequence.getBits();
        int errors = 0;

        for(int x = 0; x < bits.length; x++)
        {
            if(mBuffer[position + x] != bits[x])
            {
                errors++;
            }
        }

        return errors;
    }

    private void emit(TetraTrainingSequence type, int burstLength)
    {
        float[] softBits = new float[burstLength];

        for(int x = 0; x < burstLength; x++)
        {
            softBits[x] = mBuffer[x] ? 1.0f : -1.0f;
        }

        //Timeslot periods are 255 symbols (510 bits) regardless of the burst length
        int slots = mPreviousBurstEnd < 0 ? 1 :
            (int)Math.max(1, Math.round((mDiscardedBits - mPreviousBurstEnd) / 510.0) + 1);
        mPreviousBurstEnd = mDiscardedBits + burstLength;
        long timestamp = mStartTimestamp + mDiscardedBits / 36;
        mBurstListener.receive(new TetraBurst(type, softBits, 1.0f, slots, timestamp));
    }

    private void discard(int count)
    {
        System.arraycopy(mBuffer, count, mBuffer, 0, mCount - count);
        mCount -= count;
        mDiscardedBits += count;
    }
}
