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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.dsp.c4fm.C4FMMessageFramer;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.ysf.coding.YSFChannelCoding;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageFactory;
import io.github.dsheirer.module.decode.ysf.sync.YSFHardSyncDetector;
import io.github.dsheirer.module.decode.ysf.sync.YSFSyncDetector;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.Arrays;

/**
 * Frames the demodulated YSF dibit stream into 960-bit (100 ms) frames: a 40-bit frame sync followed by the 920-bit
 * frame payload.  The symbol processor notifies this framer of each sync detection.  Once a frame is framed, the
 * framer also checks for the next frame's sync at the expected location so that a missed sync detection doesn't lose
 * the frame.
 */
public class YSFMessageFramer extends C4FMMessageFramer
{
    private static final int FRAME_LENGTH = 480;
    private static final int SYNC_LENGTH = YSFSyncDetector.SYNC_DIBIT_LENGTH;
    private static final int PAYLOAD_LENGTH = FRAME_LENGTH - SYNC_LENGTH;
    private static final int SYNC_DETECTION_BIT_ERROR_THRESHOLD = 8;
    private static final int SYMBOL_RATE = 4800;
    private static final int COARSE_SYNC_LOSS_THRESHOLD = SYMBOL_RATE + FRAME_LENGTH;
    private static final long SYNC_PATTERN = YSFSyncDetector.SYNC_PATTERN;

    private final Dibit[] mDibitBuffer = new Dibit[FRAME_LENGTH];
    //Soft symbols (radians) parallel to the dibit buffer, or NaN when the soft symbol wasn't provided
    private final float[] mSoftSymbolBuffer = new float[FRAME_LENGTH];
    private final YSFMessageFactory mMessageFactory = new YSFMessageFactory();
    private final Listener<IMessage> mMessageListener;
    private final YSFHardSyncDetector mHardSyncDetector = new YSFHardSyncDetector();
    private float mCurrentSoftSymbol = Float.NaN;
    private boolean mSyncDetected = false;
    private int mDibitBufferPointer = 0;
    private int mDibitSinceTimestampCounter = 0;
    private int mDibitsSinceLastMessage = FRAME_LENGTH;
    private long mReferenceTimestamp = 0;

    /**
     * Constructs an instance
     * @param messageListener to receive framed messages
     */
    public YSFMessageFramer(Listener<IMessage> messageListener)
    {
        mMessageListener = messageListener;
        Arrays.fill(mDibitBuffer, Dibit.D00_PLUS_1);
        Arrays.fill(mSoftSymbolBuffer, Float.NaN);
    }

    /**
     * Sets or updates the current dibit stream time from an incoming sample buffer.
     * @param time to use as a reference timestamp.
     */
    public void setTimestamp(long time)
    {
        mReferenceTimestamp = time;
        mDibitSinceTimestampCounter = 0;
    }

    /**
     * Calculates the timestamp accurate to the currently received dibit.
     * @return timestamp in milliseconds.
     */
    private long getTimestamp()
    {
        if(mReferenceTimestamp > 0)
        {
            return mReferenceTimestamp + (long)(1000.0 * mDibitSinceTimestampCounter / SYMBOL_RATE);
        }
        else
        {
            mDibitSinceTimestampCounter = 0;
            return System.currentTimeMillis();
        }
    }

    /**
     * Dispatches the frame once it's complete.
     * @return true if any of the messages from the frame are valid.
     */
    private boolean dispatchFrame()
    {
        CorrectedBinaryMessage payload = new CorrectedBinaryMessage(YSFChannelCoding.PAYLOAD_LENGTH);
        float[] softBits = new float[YSFChannelCoding.PAYLOAD_LENGTH];
        boolean softAvailable = true;

        //The buffer pointer is the start of the completed frame (sync), so the payload starts after the sync
        int bufferPointer = (mDibitBufferPointer + SYNC_LENGTH) % FRAME_LENGTH;

        for(int x = 0; x < PAYLOAD_LENGTH; x++)
        {
            float softSymbol = mSoftSymbolBuffer[bufferPointer];
            Dibit dibit = mDibitBuffer[bufferPointer++];
            payload.add(dibit.getBit1(), dibit.getBit2());

            if(Float.isNaN(softSymbol))
            {
                softAvailable = false;
            }
            else
            {
                setSoftBits(softSymbol, softBits, x * 2);
            }

            bufferPointer %= FRAME_LENGTH;
        }

        boolean valid = false;

        for(YSFMessage message : mMessageFactory.create(payload, softAvailable ? softBits : null, getTimestamp()))
        {
            valid |= message.isValid();
            dispatch(message);
        }

        mDibitsSinceLastMessage = 0;
        return valid;
    }

    /**
     * Bit errors for the most recent 20 dibits in the buffer against the sync pattern.
     */
    private int checkSync()
    {
        long value = 0;
        int pointer = mDibitBufferPointer - SYNC_LENGTH;

        if(pointer < 0)
        {
            pointer += FRAME_LENGTH;
        }

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            value = (value << 2) + mDibitBuffer[pointer++].getValue();
            pointer %= FRAME_LENGTH;
        }

        return Long.bitCount(value ^ SYNC_PATTERN);
    }

    /**
     * Dispatches the message to the listener
     */
    private void dispatch(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }

    /**
     * Notification that the sync pattern was detected.  The most recently received dibit should be the last symbol of
     * the sync pattern and the next dibit received should be the start of the frame payload.
     */
    @Override
    public void syncDetected()
    {
        //Ignore false/extra sync when we're already in sync detection
        if(!mSyncDetected)
        {
            mSyncDetected = true;

            //Update sync loss accounting when we have more/less than the expected sync pattern symbol count.
            if(mDibitsSinceLastMessage > SYNC_LENGTH)
            {
                dispatch(new SyncLossMessage(getTimestamp(), (mDibitsSinceLastMessage - SYNC_LENGTH) * 2,
                    Protocol.YSF));
                mDibitsSinceLastMessage = SYNC_LENGTH;
                mMessageFactory.reset();
            }
            else if(mDibitsSinceLastMessage < SYNC_LENGTH)
            {
                mDibitsSinceLastMessage = SYNC_LENGTH;
            }
        }
    }

    @Override
    public boolean process(Dibit symbol, float softSymbol)
    {
        mCurrentSoftSymbol = softSymbol;
        return process(symbol);
    }

    @Override
    public boolean process(Dibit symbol)
    {
        mSoftSymbolBuffer[mDibitBufferPointer] = mCurrentSoftSymbol;
        mCurrentSoftSymbol = Float.NaN;

        //When the sync detector didn't fire and we're at the expected end of the next frame's sync, check the sync
        if(!mSyncDetected && mDibitsSinceLastMessage == SYNC_LENGTH && checkSync() <= SYNC_DETECTION_BIT_ERROR_THRESHOLD)
        {
            mSyncDetected = true;
        }

        mDibitBuffer[mDibitBufferPointer++] = symbol;
        mDibitBufferPointer %= FRAME_LENGTH;
        mDibitsSinceLastMessage++;
        mDibitSinceTimestampCounter++;

        if(mSyncDetected && mDibitsSinceLastMessage == FRAME_LENGTH)
        {
            mSyncDetected = false;
            return dispatchFrame();
        }
        else if(mDibitsSinceLastMessage >= COARSE_SYNC_LOSS_THRESHOLD)
        {
            mDibitsSinceLastMessage -= SYMBOL_RATE;
            dispatch(new SyncLossMessage(getTimestamp(), SYMBOL_RATE * 2, Protocol.YSF));
            mMessageFactory.reset();
        }

        return false;
    }

    /**
     * Processes a hard decision dibit with hard sync detection, for replaying demodulated bit stream (.bits)
     * recordings where there is no symbol processor to detect the sync patterns.
     * @param dibit to process
     */
    public void processWithHardSyncDetection(Dibit dibit)
    {
        process(dibit);

        if(mHardSyncDetector.process(dibit))
        {
            syncDetected();
        }
    }
}
