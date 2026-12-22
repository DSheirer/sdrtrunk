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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dstar.coding.DSTARChannelCoding;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.List;

/**
 * Frames the demodulated D-STAR bits into the radio header, the 96-bit (20 ms) voice frames and the end of transmission.
 *
 * A transmission is a bit and frame sync, the 660-bit header, then voice frames of 72 voice bits and 24 slow data bits.
 * The data sync replaces the slow data of the first voice frame and of every 21st voice frame after it.  The framer
 * detects either polarity of the bit stream, from the polarity of the sync.
 *
 * A 24-bit sync occurs by chance in noise, so the framer isn't synchronized until a second check passes: the header
 * CRC, a data sync at its expected position or the end pattern.  Until then the messages are held, and they're
 * discarded if the check fails.  This includes joining a transmission in progress, at a data sync.
 */
public class DSTARMessageFramer
{
    private static final int BIT_RATE = DecodeConfigDSTAR.SYMBOL_RATE;
    private static final int HEADER_LENGTH = DSTARChannelCoding.HEADER_CODED_LENGTH;
    private static final int FRAME_LENGTH = VoiceFrame.FRAME_LENGTH;
    private static final int FRAMES_PER_SYNC = 21;

    /**
     * Bits for the 48-bit patterns, which are long enough to detect at any position, with bit errors: the bit sync and
     * frame sync that start a transmission, and the end pattern.
     */
    private static final long LONG_PATTERN_MASK = 0xFFFFFFFFFFFFL;
    private static final int LONG_PATTERN_LENGTH = 48;
    private static final int LONG_PATTERN_MAXIMUM_ERRORS = 3;
    private static final long START_PATTERN = 0x555555557650L;
    private static final long END_PATTERN = 0xAAAAAAAA135EL;

    /**
     * Bit errors for a data sync at the expected position, and for a sync at another position.
     */
    private static final int EXPECTED_SYNC_MAXIMUM_ERRORS = 4;
    private static final int SEARCH_SYNC_MAXIMUM_ERRORS = 1;

    /**
     * Bits either side of the expected position where a data sync realigns the frames, after a symbol timing slip.
     */
    private static final int REALIGN_BITS = 2;
    private static final int MAXIMUM_MISSED_SYNCS = 2;

    /**
     * Circular buffer of soft symbols.  A power of 2 that is longer than the header.
     */
    private static final int BUFFER_LENGTH = 1024;
    private static final int BUFFER_MASK = BUFFER_LENGTH - 1;

    private enum State
    {
        SEARCH, HEADER, VOICE
    }

    private final Listener<IMessage> mMessageListener;
    private final List<IMessage> mHeldMessages = new ArrayList<>();
    private final float[] mSymbols = new float[BUFFER_LENGTH];
    private State mState = State.SEARCH;
    private long mBits;
    private long mBitCount;
    private boolean mInverted;
    private boolean mSynchronized;
    private int mStateBits;
    private int mCandidateBits;
    private int mSearchBits;
    private int mFrameNumber;
    private int mMissedSyncs;
    private long mReferenceTimestamp;
    private int mBitsSinceTimestamp;

    /**
     * Constructs an instance
     * @param messageListener to receive framed messages
     */
    public DSTARMessageFramer(Listener<IMessage> messageListener)
    {
        mMessageListener = messageListener;
    }

    /**
     * Sets or updates the current bit stream time from an incoming sample buffer.
     * @param time to use as a reference timestamp.
     */
    public void setTimestamp(long time)
    {
        mReferenceTimestamp = time;
        mBitsSinceTimestamp = 0;
    }

    /**
     * Timestamp accurate to the currently received bit.
     */
    private long getTimestamp()
    {
        if(mReferenceTimestamp > 0)
        {
            return mReferenceTimestamp + (long)(1000.0 * mBitsSinceTimestamp / BIT_RATE);
        }

        return System.currentTimeMillis();
    }

    /**
     * Indicates if the framer is synchronized to a transmission.
     */
    public boolean isSynchronized()
    {
        return mSynchronized;
    }

    /**
     * Processes a bit
     * @param bit demodulated
     * @param symbol soft value of the bit, positive for a one.  The magnitude is the reliability.
     * @return true if the bit completes a valid header or data sync
     */
    public boolean process(boolean bit, float symbol)
    {
        mBits = (mBits << 1) | (bit ? 1 : 0);
        mSymbols[(int)(mBitCount++ & BUFFER_MASK)] = symbol;
        mBitsSinceTimestamp++;

        int startErrors = Long.bitCount((mBits ^ START_PATTERN) & LONG_PATTERN_MASK);

        //A new transmission can follow without an end pattern (ie end pattern not received)
        if(startErrors <= LONG_PATTERN_MAXIMUM_ERRORS || startErrors >= LONG_PATTERN_LENGTH - LONG_PATTERN_MAXIMUM_ERRORS)
        {
            startCandidate(DSTARSyncPattern.FRAME, startErrors > LONG_PATTERN_MAXIMUM_ERRORS);
            return false;
        }

        if(mState == State.SEARCH)
        {
            if(++mSearchBits >= BIT_RATE)
            {
                dispatchSyncLoss();
            }

            return false;
        }

        mStateBits++;
        mCandidateBits++;
        return mState == State.HEADER ? processHeader() : processVoice();
    }

    /**
     * Processes a hard decision bit with hard sync detection, for replaying demodulated bit stream (.bits) recordings
     * where there is no symbol processor to detect the syncs.
     * @param bit to process
     */
    public void processWithHardSyncDetection(boolean bit)
    {
        process(bit, bit ? 1.0f : -1.0f);

        if(!mSynchronized)
        {
            for(DSTARSyncPattern pattern : DSTARSyncPattern.values())
            {
                int errors = pattern.getBitErrors(mBits, false);

                if(errors <= SEARCH_SYNC_MAXIMUM_ERRORS ||
                    errors >= DSTARSyncPattern.LENGTH - SEARCH_SYNC_MAXIMUM_ERRORS)
                {
                    syncDetected(pattern, errors > SEARCH_SYNC_MAXIMUM_ERRORS);
                    return;
                }
            }
        }
    }

    /**
     * Notification that a sync pattern was detected and that the most recently received bit is the last bit of it.
     * Ignored when the framer is synchronized.
     * @param pattern detected
     * @param inverted true if the pattern is inverted
     */
    public void syncDetected(DSTARSyncPattern pattern, boolean inverted)
    {
        //Only an exact match replaces a sync that is still to be confirmed
        if(!mSynchronized && (mState == State.SEARCH || pattern.getBitErrors(mBits, inverted) == 0))
        {
            startCandidate(pattern, inverted);
        }
    }

    /**
     * Starts framing from a sync that ends at the current bit.
     */
    private void startCandidate(DSTARSyncPattern pattern, boolean inverted)
    {
        search();
        mInverted = inverted;
        mStateBits = 0;
        mCandidateBits = 0;
        mMissedSyncs = 0;

        if(pattern == DSTARSyncPattern.FRAME)
        {
            mState = State.HEADER;
        }
        else
        {
            //Joining a transmission in progress: the sync ends a voice frame
            mState = State.VOICE;
            mFrameNumber = 0;
            dispatchVoiceFrame();
        }
    }

    /**
     * Returns to searching for a sync, and discards any held messages.
     */
    private void search()
    {
        if(mState != State.SEARCH && !mSynchronized)
        {
            mSearchBits += mCandidateBits;
        }

        mHeldMessages.clear();
        mSynchronized = false;
        mState = State.SEARCH;
    }

    /**
     * Changes to synchronized and dispatches the held messages.
     */
    private void setSynchronized()
    {
        if(!mSynchronized)
        {
            mSynchronized = true;

            //Fewer bits than this are the bit sync of a transmission
            if(mSearchBits > FRAME_LENGTH)
            {
                dispatchSyncLoss();
            }

            mSearchBits = 0;
            mHeldMessages.forEach(mMessageListener::receive);
            mHeldMessages.clear();
        }
    }

    private void dispatchSyncLoss()
    {
        mMessageListener.receive(new SyncLossMessage(getTimestamp(), mSearchBits, Protocol.DSTAR));
        mSearchBits = 0;
    }

    /**
     * Dispatches the message, or holds it until the framer is synchronized.
     */
    private void dispatch(IMessage message)
    {
        if(mSynchronized)
        {
            mMessageListener.receive(message);
        }
        else
        {
            mHeldMessages.add(message);
        }
    }

    /**
     * Soft symbol of a recent bit with the polarity corrected.
     * @param age of the bit, where 1 is the most recent
     */
    private float getSymbol(int age)
    {
        float symbol = mSymbols[(int)((mBitCount - age) & BUFFER_MASK)];
        return mInverted ? -symbol : symbol;
    }

    /**
     * Bit value of a recent bit with the polarity corrected.
     */
    private boolean getBit(int age)
    {
        return (mSymbols[(int)((mBitCount - age) & BUFFER_MASK)] >= 0) ^ mInverted;
    }

    /**
     * Processes the most recent bit as a header bit.
     */
    private boolean processHeader()
    {
        if(mStateBits < HEADER_LENGTH)
        {
            return false;
        }

        float[] symbols = new float[HEADER_LENGTH];

        for(int x = 0; x < HEADER_LENGTH; x++)
        {
            symbols[x] = getSymbol(HEADER_LENGTH - x);
        }

        DSTARChannelCoding.Header header = DSTARChannelCoding.decodeHeader(symbols);

        if(header.valid())
        {
            setSynchronized();
        }

        dispatch(new HeaderMessage(header.data(), header.bitErrors(), getTimestamp(), header.valid(), false));
        mState = State.VOICE;
        mStateBits = 0;
        mFrameNumber = 0;
        return header.valid();
    }

    /**
     * Processes the most recent bit as a voice frame bit.
     */
    private boolean processVoice()
    {
        long bits = mInverted ? ~mBits : mBits;

        if(Long.bitCount((bits ^ END_PATTERN) & LONG_PATTERN_MASK) <= LONG_PATTERN_MAXIMUM_ERRORS)
        {
            setSynchronized();
            dispatch(new EndOfTransmission(getBits(LONG_PATTERN_LENGTH), getTimestamp()));
            search();
            return false;
        }

        int syncErrors = DSTARSyncPattern.DATA.getBitErrors(mBits, mInverted);

        if(mSynchronized && syncErrors <= SEARCH_SYNC_MAXIMUM_ERRORS)
        {
            if(mFrameNumber == 0 && mStateBits >= FRAME_LENGTH - REALIGN_BITS)
            {
                //Data sync at or before the expected position
                mStateBits = FRAME_LENGTH;
            }
            else if(mFrameNumber == 1 && mMissedSyncs > 0 && mStateBits <= REALIGN_BITS)
            {
                //Data sync after the expected position.  The frame was already dispatched.
                mStateBits = 0;
                mMissedSyncs = 0;
                return true;
            }
        }

        if(mStateBits < FRAME_LENGTH)
        {
            return false;
        }

        boolean sync = false;

        if(mFrameNumber == 0)
        {
            sync = syncErrors <= EXPECTED_SYNC_MAXIMUM_ERRORS;

            if(sync)
            {
                mMissedSyncs = 0;
                setSynchronized();
            }
            else if(!mSynchronized || ++mMissedSyncs >= MAXIMUM_MISSED_SYNCS)
            {
                search();
                return false;
            }
        }

        dispatchVoiceFrame();
        return sync;
    }

    /**
     * Dispatches the most recent bits as a voice frame.
     */
    private void dispatchVoiceFrame()
    {
        dispatch(new VoiceFrame(getBits(FRAME_LENGTH), mFrameNumber, getTimestamp()));
        mFrameNumber = (mFrameNumber + 1) % FRAMES_PER_SYNC;
        mStateBits = 0;
    }

    /**
     * Most recent bits, in transmitted order with the polarity corrected.
     */
    private CorrectedBinaryMessage getBits(int length)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);

        for(int age = length; age > 0; age--)
        {
            message.set(length - age, getBit(age));
        }

        return message;
    }
}
