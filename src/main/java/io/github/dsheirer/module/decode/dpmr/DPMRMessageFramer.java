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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.dsp.c4fm.C4FMMessageFramer;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageFactory;
import io.github.dsheirer.module.decode.dpmr.message.MessageFrame;
import io.github.dsheirer.module.decode.dpmr.message.header.PacketDataHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.sync.DPMRHardSyncDetector;
import io.github.dsheirer.module.decode.dpmr.sync.DPMRSyncPattern;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.Arrays;
import java.util.List;

/**
 * dPMR message framer.  Assembles the frames that follow each sync pattern from the symbol decisions (dibits):
 * <ul>
 *     <li>FS1: header/message frame (132 symbols), optionally followed by Appended_Data frames (132 symbols each).  A
 *     Mode 3 beacon follows the message frame with a SYScast frame (108 symbols) and the next FS1.</li>
 *     <li>FS2: superframe payload: two payload frames (180 symbols, then a channel code and 180 symbols) per FS2, with
 *     FS2 repeated every 384 symbols and FS3 ending the transmission.</li>
 *     <li>FS3: end frame (36 symbols).</li>
 *     <li>FS4: packet data header (132 symbols) followed by the packet data frames.</li>
 * </ul>
 */
public class DPMRMessageFramer extends C4FMMessageFramer
{
    private static final int SYMBOL_RATE = 2400;
    private static final int BUFFER_LENGTH = 2048;
    private static final int BUFFER_MASK = BUFFER_LENGTH - 1;
    private static final int SYNC_LENGTH = DPMRSyncPattern.DIBIT_LENGTH;
    private static final int MESSAGE_FRAME_LENGTH = DPMRMessageFactory.MESSAGE_FRAME_LENGTH / 2;
    private static final int PAYLOAD_FRAME_LENGTH = DPMRMessageFactory.PAYLOAD_FRAME_LENGTH / 2;
    private static final int CHANNEL_CODE_LENGTH = 12;
    private static final int END_FRAME_LENGTH = DPMRMessageFactory.END_FRAME_LENGTH / 2;
    private static final int SYSCAST_FRAME_LENGTH = DPMRMessageFactory.SYSCAST_FRAME_LENGTH / 2;
    //Packet data frame: channel code (12) and packet parameters (36), then the data
    private static final int PACKET_FRAME_OVERHEAD = 48;
    //Hard sync check bit errors (of 24) for a sync pattern at the expected superframe position
    private static final int EXPECTED_SYNC_MAX_BIT_ERRORS = 6;
    //Hard sync detection bit errors (of 24) for message recording replay
    private static final int HARD_SYNC_MAX_BIT_ERRORS = 2;
    //Maximum consecutive superframe syncs that can be missed (flywheel) while the control channel remains valid
    private static final int MAX_FLYWHEEL_COUNT = 2;
    //Dibits after a checked or flywheeled superframe sync position where a sync detection realigns the superframe
    private static final int SYNC_REALIGN_WINDOW = 2;
    private static final int COARSE_SYNC_LOSS_THRESHOLD = SYMBOL_RATE * 2;

    private enum State
    {
        IDLE,
        MESSAGE,
        APPENDED_DATA,
        PACKET_HEADER,
        PACKET_DATA,
        PAYLOAD_1,
        PAYLOAD_2,
        EXPECT_SYNC,
        END
    }

    private final Dibit[] mBuffer = new Dibit[BUFFER_LENGTH];
    private final DPMRMessageFactory mMessageFactory = new DPMRMessageFactory();
    private final DPMRHardSyncDetector mHardSyncDetector = new DPMRHardSyncDetector();
    private Listener<IMessage> mMessageListener;
    private DPMRSyncPattern mSyncPattern = DPMRSyncPattern.FS2;
    private State mState = State.IDLE;
    //Absolute dibit counter
    private long mDibitCount = 0;
    //Absolute dibit count where the current frame starts, and the frame length
    private long mFrameStart = 0;
    private int mFrameLength = 0;
    //Absolute dibit count through which the dibits were consumed by sync patterns or frames
    private long mConsumed = 0;
    //End of the last message frame (FS1), to detect a beacon SYScast frame before the following FS1
    private long mLastMessageFrameEnd = -1;
    private int mAppendedDataRemaining;
    private int mAppendedDataIndex;
    private int mPacketFramesRemaining;
    private int mPacketFrameLength;
    private int mSuperframeFrameNumber;
    private int mFlywheelCount;
    private boolean mControlChannelValid;
    private long mReferenceTimestamp = 0;
    private long mTimestampDibitCount = 0;

    /**
     * Constructs an instance
     * @param messageListener to receive messages
     */
    public DPMRMessageFramer(Listener<IMessage> messageListener)
    {
        mMessageListener = messageListener;
        Arrays.fill(mBuffer, Dibit.D00_PLUS_1);
    }

    /**
     * Sets the reference timestamp for the next sample buffer.
     */
    public void setTimestamp(long timestamp)
    {
        mReferenceTimestamp = timestamp;
        mTimestampDibitCount = mDibitCount;
    }

    /**
     * Timestamp for the current dibit.
     */
    private long getTimestamp()
    {
        if(mReferenceTimestamp > 0)
        {
            return mReferenceTimestamp + (1000 * (mDibitCount - mTimestampDibitCount) / SYMBOL_RATE);
        }

        return System.currentTimeMillis();
    }

    /**
     * Sets the sync pattern that triggers the next sync detection.  The symbol processor invokes this before the
     * sync detection notification.
     */
    public void setSyncPattern(DPMRSyncPattern pattern)
    {
        mSyncPattern = pattern;
    }

    /**
     * Resets the framer state.
     */
    public void reset()
    {
        mState = State.IDLE;
        mMessageFactory.reset();
        mFlywheelCount = 0;
        mLastMessageFrameEnd = -1;
    }

    @Override
    public void syncDetected()
    {
        DPMRSyncPattern pattern = mSyncPattern;

        //FS1 and FS4 are 24 symbols, of which the soft sync detector correlates the final 12: verify the full pattern
        if(pattern.hasLeadingPattern() && getBitErrors(pattern, mDibitCount) > EXPECTED_SYNC_MAX_BIT_ERRORS * 2)
        {
            return;
        }

        switch(mState)
        {
            case IDLE, EXPECT_SYNC:
                break;
            case PAYLOAD_1:
                //A superframe sync detection just after the expected position (already checked or flywheeled)
                //realigns the superframe
                if((pattern == DPMRSyncPattern.FS2 || pattern == DPMRSyncPattern.FS3) &&
                    mDibitCount - mFrameStart <= SYNC_REALIGN_WINDOW)
                {
                    mState = State.EXPECT_SYNC;
                    break;
                }
                //Fall through
            default:
                //While collecting a frame, only a new transmission (FS1 or FS4) interrupts the frame.
                if(pattern != DPMRSyncPattern.FS1 && pattern != DPMRSyncPattern.FS4)
                {
                    return;
                }
                break;
        }

        startSync(pattern, mDibitCount);
    }

    /**
     * Starts frame collection after a sync pattern that ended at the dibit count.
     */
    private void startSync(DPMRSyncPattern pattern, long syncEnd)
    {
        int syncLength = pattern.hasLeadingPattern() ? SYNC_LENGTH * 2 : SYNC_LENGTH;
        long syncStart = syncEnd - syncLength;

        if(pattern == DPMRSyncPattern.FS1 && mLastMessageFrameEnd >= 0 &&
            syncStart - mLastMessageFrameEnd == SYSCAST_FRAME_LENGTH && mConsumed <= mLastMessageFrameEnd)
        {
            //Mode 3 beacon: a SYScast frame precedes the FS1
            BinaryMessage frame = getBits(mLastMessageFrameEnd, SYSCAST_FRAME_LENGTH);
            dispatch(mMessageFactory.createSysCast(frame, getTimestamp()));
            mConsumed = syncStart;
        }

        if(syncStart > mConsumed)
        {
            dispatch(new SyncLossMessage(getTimestamp(), (int)Math.min(Integer.MAX_VALUE / 2, syncStart - mConsumed) * 2,
                Protocol.DPMR));

            if(mState != State.EXPECT_SYNC)
            {
                mMessageFactory.reset();
            }
        }

        mConsumed = syncEnd;
        mFrameStart = syncEnd;

        switch(pattern)
        {
            case FS1 ->
            {
                mState = State.MESSAGE;
                mFrameLength = MESSAGE_FRAME_LENGTH;
            }
            case FS2 ->
            {
                //A superframe sync starts frames 1 and 2, or frames 3 and 4 when it follows frames 1 and 2.
                mSuperframeFrameNumber = (mState == State.EXPECT_SYNC && mSuperframeFrameNumber == 2) ? 2 : 0;
                mState = State.PAYLOAD_1;
                mFrameLength = PAYLOAD_FRAME_LENGTH;
            }
            case FS3 ->
            {
                mState = State.END;
                mFrameLength = END_FRAME_LENGTH;
            }
            case FS4 ->
            {
                mState = State.PACKET_HEADER;
                mFrameLength = MESSAGE_FRAME_LENGTH;
            }
        }

        if(pattern != DPMRSyncPattern.FS2)
        {
            mFlywheelCount = 0;
        }
    }

    /**
     * Bit errors between the sync pattern and the dibits that end at the dibit count.
     */
    private int getBitErrors(DPMRSyncPattern pattern, long end)
    {
        long value = getValue(end - SYNC_LENGTH);
        int errors = Long.bitCount(value ^ pattern.getPattern());

        if(pattern.hasLeadingPattern())
        {
            errors += Long.bitCount(getValue(end - SYNC_LENGTH * 2) ^ pattern.getLeadingPattern());
        }

        return errors;
    }

    /**
     * 24-bit value of the 12 dibits that start at the absolute dibit count.
     */
    private long getValue(long start)
    {
        long value = 0;

        for(long x = start; x < start + SYNC_LENGTH; x++)
        {
            value = (value << 2) | mBuffer[(int)(x & BUFFER_MASK)].getValue();
        }

        return value;
    }

    /**
     * Bits of the dibits that start at the absolute dibit count.
     */
    private BinaryMessage getBits(long start, int dibitLength)
    {
        BinaryMessage message = new BinaryMessage(dibitLength * 2);

        for(int x = 0; x < dibitLength; x++)
        {
            Dibit dibit = mBuffer[(int)((start + x) & BUFFER_MASK)];

            if(dibit.getBit1())
            {
                message.set(x * 2);
            }

            if(dibit.getBit2())
            {
                message.set(x * 2 + 1);
            }
        }

        return message;
    }

    @Override
    public boolean process(Dibit dibit)
    {
        mBuffer[(int)(mDibitCount & BUFFER_MASK)] = dibit;
        mDibitCount++;

        if(mState == State.IDLE)
        {
            if(mDibitCount - mConsumed >= COARSE_SYNC_LOSS_THRESHOLD)
            {
                dispatch(new SyncLossMessage(getTimestamp(), SYMBOL_RATE * 2, Protocol.DPMR));
                mConsumed += SYMBOL_RATE;
                mMessageFactory.reset();
            }

            return false;
        }

        if(mState == State.EXPECT_SYNC)
        {
            //The sync detection arrives after the final sync dibit: decide on the first dibit after the sync
            if(mDibitCount == mFrameStart + SYNC_LENGTH + 1)
            {
                checkExpectedSync();
            }

            return false;
        }

        if(mDibitCount - mFrameStart == mFrameLength)
        {
            return frameComplete();
        }

        return false;
    }

    /**
     * Checks the sync at the expected superframe position when the sync detector didn't detect it.
     */
    private void checkExpectedSync()
    {
        long syncEnd = mFrameStart + SYNC_LENGTH;
        int fs2 = getBitErrors(DPMRSyncPattern.FS2, syncEnd);
        int fs3 = getBitErrors(DPMRSyncPattern.FS3, syncEnd);

        if(fs3 < fs2 && fs3 <= EXPECTED_SYNC_MAX_BIT_ERRORS)
        {
            startSync(DPMRSyncPattern.FS3, syncEnd);
        }
        else if(fs2 <= EXPECTED_SYNC_MAX_BIT_ERRORS)
        {
            startSync(DPMRSyncPattern.FS2, syncEnd);
        }
        else if(mControlChannelValid && mFlywheelCount < MAX_FLYWHEEL_COUNT)
        {
            mFlywheelCount++;
            startSync(DPMRSyncPattern.FS2, syncEnd);
        }
        else
        {
            mState = State.IDLE;
            mMessageFactory.reset();
            return;
        }
    }

    /**
     * Processes the completed frame and advances the state.
     * @return true if a valid message was decoded
     */
    private boolean frameComplete()
    {
        long timestamp = getTimestamp();
        BinaryMessage frame = getBits(mFrameStart, mFrameLength);
        long frameEnd = mFrameStart + mFrameLength;
        mConsumed = frameEnd;
        boolean valid = false;

        switch(mState)
        {
            case MESSAGE, APPENDED_DATA ->
            {
                boolean appended = mState == State.APPENDED_DATA;
                DPMRMessage message = mMessageFactory.createMessageFrame(frame, timestamp, false,
                    appended ? mAppendedDataIndex : -1);
                valid = message.isValid();
                dispatch(message);

                if(appended)
                {
                    mAppendedDataIndex++;
                    mAppendedDataRemaining--;
                }
                else
                {
                    mLastMessageFrameEnd = frameEnd;
                    mAppendedDataIndex = 0;
                    mAppendedDataRemaining = message instanceof MessageFrame messageFrame ?
                        messageFrame.getAppendedDataCount() : 0;
                }

                if(mAppendedDataRemaining > 0 && valid)
                {
                    mState = State.APPENDED_DATA;
                    mFrameStart = frameEnd;
                    mFrameLength = MESSAGE_FRAME_LENGTH;
                }
                else
                {
                    mState = State.IDLE;
                }
            }
            case PACKET_HEADER ->
            {
                DPMRMessage message = mMessageFactory.createMessageFrame(frame, timestamp, true, -1);
                valid = message.isValid();
                dispatch(message);

                if(message instanceof PacketDataHeader header && header.hasPacketParameters())
                {
                    mState = State.PACKET_DATA;
                    mPacketFramesRemaining = header.getFrameCount();
                    mPacketFrameLength = PACKET_FRAME_OVERHEAD + header.getFrameDataLength() / 2;
                    mFrameStart = frameEnd;
                    mFrameLength = mPacketFrameLength;
                }
                else
                {
                    mState = State.IDLE;
                }
            }
            case PACKET_DATA ->
            {
                //Skip the channel code at the start of the packet data frame
                BinaryMessage data = frame.getSubMessage(CHANNEL_CODE_LENGTH * 2, frame.size());
                DPMRMessage message = mMessageFactory.createPacketData(data, timestamp);
                valid = message.isValid();
                dispatch(message);
                mPacketFramesRemaining--;

                if(mPacketFramesRemaining > 0)
                {
                    mFrameStart = frameEnd;
                }
                else
                {
                    mState = State.IDLE;
                }
            }
            case PAYLOAD_1, PAYLOAD_2 ->
            {
                //The second payload frame starts with the channel code
                BinaryMessage payload = mState == State.PAYLOAD_2 ?
                    frame.getSubMessage(CHANNEL_CODE_LENGTH * 2, frame.size()) : frame;
                List<DPMRMessage> messages = mMessageFactory.createPayloadFrame(payload, timestamp,
                    mSuperframeFrameNumber);
                mControlChannelValid = false;

                for(DPMRMessage message : messages)
                {
                    if(message instanceof ControlChannel)
                    {
                        mControlChannelValid = true;
                        mFlywheelCount = 0;
                    }

                    valid |= message.isValid();
                }

                dispatch(messages);
                mSuperframeFrameNumber++;
                mFrameStart = frameEnd;

                if(mState == State.PAYLOAD_1)
                {
                    mState = State.PAYLOAD_2;
                    mFrameLength = CHANNEL_CODE_LENGTH + PAYLOAD_FRAME_LENGTH;
                }
                else
                {
                    mSuperframeFrameNumber %= 4;
                    mState = State.EXPECT_SYNC;
                    mFrameLength = SYNC_LENGTH;
                }
            }
            case END ->
            {
                DPMRMessage message = mMessageFactory.createEndFrame(frame, timestamp);
                valid = message.isValid();
                dispatch(message);
                mState = State.IDLE;
            }
            default -> mState = State.IDLE;
        }

        return valid;
    }

    private void dispatch(List<DPMRMessage> messages)
    {
        for(DPMRMessage message : messages)
        {
            dispatch(message);
        }
    }

    private void dispatch(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }

    /**
     * Processes the dibit with hard sync detection, for replay of demodulated bit stream recordings.
     */
    public void processWithHardSyncDetection(Dibit dibit)
    {
        process(dibit);
        mHardSyncDetector.process(dibit);
        DPMRSyncPattern pattern = mHardSyncDetector.getBestMatch(HARD_SYNC_MAX_BIT_ERRORS);

        if(pattern != null)
        {
            setSyncPattern(pattern);
            syncDetected();
        }
    }
}
