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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.dsp.c4fm.C4FMMessageFramer;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.m17.coding.M17ChannelCoding;
import io.github.dsheirer.module.decode.m17.message.EndOfTransmission;
import io.github.dsheirer.module.decode.m17.message.M17Message;
import io.github.dsheirer.module.decode.m17.message.M17MessageFactory;
import io.github.dsheirer.module.decode.m17.message.PacketFrame;
import io.github.dsheirer.module.decode.m17.message.StreamFrame;
import io.github.dsheirer.module.decode.m17.sync.M17SyncPattern;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Frames the demodulated M17 dibit stream into 384-bit (40 ms) frames: a 16-bit sync and a 368-bit payload.
 *
 * The sync is so short that noise and frame payloads regularly match it.  So, the framer treats each sync detection as
 * a candidate frame, any number of which can overlap, and the error checks of the frame decide which are real.  Failed
 * candidates are discarded.  Once a frame is valid, the framer is locked: frames follow each other without gaps, so
 * each following frame is decoded at its expected location, whether or not its sync is detected, until the transmission
 * ends or consecutive frames fail.
 */
public class M17MessageFramer extends C4FMMessageFramer
{
    public static final int FRAME_LENGTH = 192;
    private static final int SYNC_LENGTH = M17SyncPattern.DIBIT_LENGTH;
    private static final int PAYLOAD_LENGTH = FRAME_LENGTH - SYNC_LENGTH;
    private static final int SYMBOL_RATE = DecodeConfigM17.SYMBOL_RATE;
    //Symbol history, a power of 2 that exceeds two frames, for recovering a link setup
    private static final int BUFFER_LENGTH = 512;
    private static final int BUFFER_MASK = BUFFER_LENGTH - 1;
    //Detected sync can be this many symbols from the expected location when locked
    private static final int SYNC_TOLERANCE = 1;
    private static final int MAXIMUM_SYNC_BIT_ERRORS = 3;
    private static final int MAXIMUM_END_BIT_ERRORS = 2;
    private static final int MAXIMUM_HARD_SYNC_BIT_ERRORS = 2;
    //Lower when locked, as the end of transmission pattern shifted by a symbol is 2 bits from the link setup pattern
    private static final int MAXIMUM_LOCKED_HARD_SYNC_BIT_ERRORS = 1;
    private static final int MAXIMUM_CANDIDATES = 16;
    private static final int MAXIMUM_CONSECUTIVE_FAILURES = 3;
    //Soft bit value when only the symbol decision is available
    private static final float HARD_BIT = 1.0f;

    private final Dibit[] mDibits = new Dibit[BUFFER_LENGTH];
    private final float[] mSoftSymbols = new float[BUFFER_LENGTH];
    private final List<Candidate> mCandidates = new ArrayList<>();
    private final M17MessageFactory mMessageFactory = new M17MessageFactory();
    private final Listener<IMessage> mMessageListener;
    private M17SyncPattern mSyncPattern = M17SyncPattern.STREAM;
    private M17SyncPattern mFramePattern = M17SyncPattern.STREAM;
    private float mCurrentSoftSymbol = Float.NaN;
    private boolean mLocked = false;
    private int mFailures = 0;
    //Positions are counts of symbols received
    private long mPosition = 0;
    private long mExpectedStart = -1;
    private long mAccountedPosition = 0;
    private long mTimestampPosition = 0;
    private long mReferenceTimestamp = 0;

    /**
     * Candidate frame
     * @param pattern of the sync
     * @param start position of the first payload symbol
     */
    private record Candidate(M17SyncPattern pattern, long start)
    {
    }

    /**
     * Constructs an instance
     * @param messageListener to receive framed messages
     */
    public M17MessageFramer(Listener<IMessage> messageListener)
    {
        mMessageListener = messageListener;
        java.util.Arrays.fill(mDibits, Dibit.D00_PLUS_1);
        java.util.Arrays.fill(mSoftSymbols, Float.NaN);
    }

    /**
     * Sets or updates the current dibit stream time from an incoming sample buffer.
     * @param time to use as a reference timestamp.
     */
    public void setTimestamp(long time)
    {
        mReferenceTimestamp = time;
        mTimestampPosition = mPosition;
    }

    /**
     * Timestamp of the most recent symbol
     */
    private long getTimestamp()
    {
        return mReferenceTimestamp > 0 ?
            mReferenceTimestamp + (long)(1000.0 * (mPosition - mTimestampPosition) / SYMBOL_RATE) :
            System.currentTimeMillis();
    }

    /**
     * Indicates if the framer is locked to a transmission, following a valid frame.
     */
    public boolean isLocked()
    {
        return mLocked;
    }

    /**
     * Indicates if a sync detection is allowed at the next symbol.  When locked, only a sync that ends at the start of
     * the next frame's payload is allowed.
     */
    public boolean isSyncAllowed()
    {
        return !mLocked || isExpected(mPosition + 1);
    }

    private boolean isExpected(long start)
    {
        return Math.abs(start - mExpectedStart) <= SYNC_TOLERANCE;
    }

    /**
     * Sets the pattern of the sync that syncDetected() is about to report
     */
    public void setSyncPattern(M17SyncPattern pattern)
    {
        mSyncPattern = pattern;
    }

    /**
     * Notification that a sync pattern was detected and that the most recently processed symbol is its final symbol.
     */
    @Override
    public void syncDetected()
    {
        if(!mLocked || isExpected(mPosition))
        {
            addCandidate(mSyncPattern, mPosition);
        }
    }

    private void addCandidate(M17SyncPattern pattern, long start)
    {
        if(mCandidates.size() >= MAXIMUM_CANDIDATES)
        {
            mCandidates.removeFirst();
        }

        mCandidates.add(new Candidate(pattern, start));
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
        //Check for a missed sync once any detection within the tolerance has been reported
        if(mLocked && mPosition == mExpectedStart + SYNC_TOLERANCE)
        {
            checkExpectedSync();
        }

        int index = (int)(mPosition & BUFFER_MASK);
        mDibits[index] = symbol;
        mSoftSymbols[index] = mCurrentSoftSymbol;
        mCurrentSoftSymbol = Float.NaN;
        mPosition++;
        boolean valid = false;

        if(!mCandidates.isEmpty())
        {
            valid = processCandidates();
        }

        if(mPosition - mAccountedPosition >= SYMBOL_RATE + 2 * FRAME_LENGTH)
        {
            //Leaves the most recent symbols, as they can be part of a frame
            dispatchSyncLoss(mAccountedPosition + SYMBOL_RATE);
        }

        return valid;
    }

    /**
     * Processes a hard decision dibit with hard sync detection, for replaying demodulated bit stream (.bits)
     * recordings where there is no symbol processor to detect the sync patterns.
     * @param dibit to process
     */
    public void processWithHardSyncDetection(Dibit dibit)
    {
        process(dibit);

        if(!mLocked || isExpected(mPosition))
        {
            int value = getSyncValue(mPosition);
            M17SyncPattern pattern = M17SyncPattern.closest(value);

            if(pattern.getBitErrors(value) <=
                (mLocked ? MAXIMUM_LOCKED_HARD_SYNC_BIT_ERRORS : MAXIMUM_HARD_SYNC_BIT_ERRORS))
            {
                setSyncPattern(pattern);
                syncDetected();
            }
        }
    }

    /**
     * When the sync of the next frame wasn't detected, adds a candidate for it from the symbol decisions, or detects
     * the end of the transmission.
     */
    private void checkExpectedSync()
    {
        for(Candidate candidate: mCandidates)
        {
            if(isExpected(candidate.start()))
            {
                return;
            }
        }

        int value = getSyncValue(mExpectedStart);
        M17SyncPattern pattern = M17SyncPattern.closest(value);

        int endErrors = Integer.bitCount(value ^ M17SyncPattern.END_OF_TRANSMISSION);

        if(endErrors <= MAXIMUM_END_BIT_ERRORS && endErrors < pattern.getBitErrors(value))
        {
            endTransmission();
            mAccountedPosition = mPosition;
            dispatch(new EndOfTransmission(getTimestamp()));
            return;
        }

        //Fall back to the type of frame that continues the transmission.  A link setup doesn't identify it reliably, as
        //stream frames follow a stream link setup and packet frames follow a packet link setup.
        boolean usable = pattern.getBitErrors(value) <= MAXIMUM_SYNC_BIT_ERRORS ||
            mFramePattern == M17SyncPattern.LINK_SETUP;
        addCandidate(usable ? pattern : mFramePattern, mExpectedStart);
    }

    /**
     * Value of the 8 symbols that precede the position
     */
    private int getSyncValue(long position)
    {
        int value = 0;

        for(int x = SYNC_LENGTH; x > 0; x--)
        {
            value = (value << 2) | mDibits[(int)((position - x) & BUFFER_MASK)].getValue();
        }

        return value;
    }

    /**
     * Decodes the candidates that are complete
     * @return true if one is a valid frame
     */
    private boolean processCandidates()
    {
        Candidate complete = null;
        Iterator<Candidate> it = mCandidates.iterator();

        while(it.hasNext() && complete == null)
        {
            Candidate candidate = it.next();

            if(mPosition - candidate.start() >= PAYLOAD_LENGTH)
            {
                it.remove();
                complete = candidate;
            }
        }

        return complete != null && decode(complete);
    }

    /**
     * Decodes the candidate frame
     * @return true if it's valid
     */
    private boolean decode(Candidate candidate)
    {
        boolean expected = mLocked && isExpected(candidate.start());
        List<M17Message> messages = mMessageFactory.create(candidate.pattern(), getSoftBits(candidate.start()),
            getTimestamp(), expected);
        M17Message frame = messages.getLast();

        if(frame.isValid())
        {
            long start = candidate.start() - SYNC_LENGTH;

            if(!expected && candidate.pattern() != M17SyncPattern.LINK_SETUP && recoverLinkSetup(start))
            {
                //The link setup describes the content of the frame
                messages = mMessageFactory.create(candidate.pattern(), getSoftBits(candidate.start()), getTimestamp(),
                    false);
                frame = messages.getLast();
            }

            //The other candidates overlap this frame
            mCandidates.clear();

            if(start > mAccountedPosition + SYNC_TOLERANCE)
            {
                dispatchSyncLoss(start);
            }

            mFailures = 0;
            mLocked = true;
            mFramePattern = candidate.pattern();
            mExpectedStart = candidate.start() + FRAME_LENGTH;
        }
        else if(expected)
        {
            mExpectedStart = candidate.start() + FRAME_LENGTH;

            if(++mFailures >= MAXIMUM_CONSECUTIVE_FAILURES)
            {
                endTransmission();
            }
        }
        else
        {
            //False sync detection
            return false;
        }

        mAccountedPosition = mPosition;

        for(M17Message message: messages)
        {
            dispatch(message);
        }

        if(frame.isValid() && ((frame instanceof StreamFrame stream && stream.isEndOfStream()) ||
            (frame instanceof PacketFrame packet && packet.isFinal())))
        {
            endTransmission();
        }

        return frame.isValid();
    }

    /**
     * Attempts to decode the frame that precedes the first valid frame as a link setup, for when the link setup's sync
     * was missed.  The sync of the first frame of a transmission is received before any timing correction, so it's
     * regularly damaged when the payload that follows it isn't, and always in a recording of the symbol decisions.  The
     * CRC determines if it's a link setup.
     * @param end position of the preceding frame
     * @return true if the link setup was recovered and dispatched
     */
    private boolean recoverLinkSetup(long end)
    {
        long start = end - PAYLOAD_LENGTH;

        if(start - SYNC_LENGTH < mAccountedPosition)
        {
            return false;
        }

        long timestamp = getTimestamp() - 1000L * FRAME_LENGTH / SYMBOL_RATE;
        M17Message linkSetup = mMessageFactory.create(M17SyncPattern.LINK_SETUP, getSoftBits(start), timestamp, false)
            .getLast();

        if(!linkSetup.isValid())
        {
            return false;
        }

        if(start - SYNC_LENGTH > mAccountedPosition + SYNC_TOLERANCE)
        {
            dispatchSyncLoss(start - SYNC_LENGTH);
        }

        mAccountedPosition = end;
        dispatch(linkSetup);
        return true;
    }

    /**
     * Resets at the end of a transmission
     */
    private void endTransmission()
    {
        mLocked = false;
        mFailures = 0;
        mCandidates.clear();
        mMessageFactory.reset();
    }

    /**
     * Soft bits of the frame payload that starts at the position
     */
    private float[] getSoftBits(long start)
    {
        float[] bits = new float[M17ChannelCoding.PAYLOAD_LENGTH];

        for(int x = 0; x < PAYLOAD_LENGTH; x++)
        {
            int index = (int)((start + x) & BUFFER_MASK);

            if(Float.isNaN(mSoftSymbols[index]))
            {
                bits[x * 2] = mDibits[index].getBit1() ? HARD_BIT : -HARD_BIT;
                bits[x * 2 + 1] = mDibits[index].getBit2() ? HARD_BIT : -HARD_BIT;
            }
            else
            {
                setSoftBits(mSoftSymbols[index], bits, x * 2);
            }
        }

        return bits;
    }

    /**
     * Dispatches a sync loss for the symbols up to the position that aren't part of a frame
     */
    private void dispatchSyncLoss(long position)
    {
        dispatch(new SyncLossMessage(getTimestamp(), (int)(position - mAccountedPosition) * 2, Protocol.M17));
        mAccountedPosition = position;
    }

    private void dispatch(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }
}
