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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetrapol.coding.Scrambler;
import io.github.dsheirer.module.decode.tetrapol.phy.IFrameListener;
import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameDecoder;
import io.github.dsheirer.sample.Listener;

/**
 * TETRAPOL message framer.  Receives synchronized soft symbol frames, identifies the scrambling code (SCR) of the
 * channel, decodes each frame (descrambling, deinterleaving, convolutional decoding and CRC check) and passes the
 * decoded frames to the logical channel processor that assembles and creates the messages.
 *
 * Scrambling code detection: each of the 128 scrambling codes is tested against each frame and the codes that produce
 * a valid data frame are scored.  Because the frame CRC is only 5 bits and some code pairs are structurally related,
 * a wrong code can produce a valid frame for a large fraction of frames, so the detection accumulates a score over
 * many frames (+1 for a valid frame, -2 for an invalid frame) and locks to a code that leads all other codes by a
 * margin.  Frames that no code decodes are not scored.  The leading code must also have validated several distinct
 * frames: a repeated frame is the same CRC trial again, so a transmitter repeating one frame would otherwise turn a
 * single chance CRC pass into a lock.  The lock is released after a run of consecutive invalid frames.
 *
 * Frames received while the code is being detected are buffered and decoded once the code locks, so the messages
 * from the start of a transmission aren't lost to the detection time.
 */
public class MessageFramer implements IFrameListener
{
    private static final int SCR_SCORE_MAX = 30;
    private static final int SCR_LOCK_SCORE = 8;
    private static final int SCR_LOCK_MARGIN = 5;
    private static final int SCR_UNLOCK_INVALID_FRAMES = 60;
    /**
     * Minimum count of distinct (non-repeated) frames that the leading code must have validated to lock.  A chance CRC
     * pass on a frame that the transmitter repeats scores on every repeat, but it is a single distinct frame.
     */
    private static final int SCR_LOCK_DISTINCT_FRAMES = 4;
    /**
     * Score and margin to lock again to the code that was previously locked on the channel.  The code of a channel
     * doesn't change, so the prior lock is the evidence, and an idle channel that repeats one frame can relock.
     */
    private static final int SCR_RELOCK_SCORE = 3;
    private static final int SCR_RELOCK_MARGIN = 2;
    /**
     * Window of frames over which the decode rate is measured, and the count of frames in the window that must fail to
     * decode for the frame synchronizer to be asked to try another alignment.  A rate is used rather than a run of
     * consecutive failures, because a false alignment can still pass the CRC for an occasional frame.
     */
    private static final int REALIGN_WINDOW_FRAMES = 25;
    private static final int REALIGN_UNDECODABLE_FRAMES = 13;
    /**
     * Number of recent distinct frames that a new frame is compared against for repetition.
     */
    private static final int RECENT_FRAME_COUNT = 32;
    /**
     * Maximum differing hard decisions (of 152) for a frame to be treated as a repeat of a recently scored frame.
     * Distinct frames differ in about half of their bits.
     */
    private static final int REPEAT_MAX_DIFFERENCES = 20;
    private static final int FRAME_WORDS = 3;
    /**
     * Maximum frames held while the scrambling code is detected (20 seconds).
     */
    private static final int MAX_PENDING_FRAMES = 1000;
    private final java.util.ArrayDeque<PendingFrame> mPendingFrames = new java.util.ArrayDeque<>();
    private final DecodeConfigTetrapol mConfig;
    private final FrameDecoder mFrameDecoder;
    private final ChannelProcessor mChannelProcessor;
    private final int[] mScrScores = new int[Scrambler.SCRAMBLING_PARAMETER_COUNT];
    private final boolean[] mScrValid = new boolean[Scrambler.SCRAMBLING_PARAMETER_COUNT];
    private final int[] mScrDistinctFrames = new int[Scrambler.SCRAMBLING_PARAMETER_COUNT];
    private final long[][] mRecentFrames = new long[RECENT_FRAME_COUNT][FRAME_WORDS];
    private final long[] mFrameBits = new long[FRAME_WORDS];
    private int mRecentFrameCount;
    private int mRecentFramePointer;
    private int mScramblingCode = -1;
    private int mLastScramblingCode = -1;
    private int mConsecutiveInvalidFrames;
    private int mWindowFrames;
    private int mWindowUndecodableFrames;
    private boolean mReplaying;
    private Listener<Frame> mFrameListener;
    private Runnable mRealignmentRequestListener;

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public MessageFramer(DecodeConfigTetrapol config)
    {
        mConfig = config;
        Band band = config.getBand() != null ? config.getBand() : Band.UHF;
        mFrameDecoder = new FrameDecoder(band);
        mChannelProcessor = new ChannelProcessor();
        mChannelProcessor.setDataChannel(config.isDataChannel());

        if(!config.isAutomaticScramblingCode())
        {
            mScramblingCode = config.getScramblingCode();
        }
    }

    /**
     * Registers the listener for decoded messages
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mChannelProcessor.setMessageListener(listener);
    }

    /**
     * Optional listener for decoded frames (testing and diagnostics)
     */
    public void setFrameListener(Listener<Frame> listener)
    {
        mFrameListener = listener;
    }

    /**
     * Registers the listener that asks the frame synchronizer to try another frame alignment when the frames at the
     * current alignment persistently fail to decode.
     */
    public void setRealignmentRequestListener(Runnable listener)
    {
        mRealignmentRequestListener = listener;
    }

    /**
     * Tracks the decode rate over a window of frames and requests another frame alignment when most of the frames in
     * the window don't decode.
     * @param decodable true when the frame decoded
     */
    private void updateDecodeRate(boolean decodable)
    {
        mWindowFrames++;

        if(!decodable)
        {
            mWindowUndecodableFrames++;
        }

        if(mWindowFrames >= REALIGN_WINDOW_FRAMES)
        {
            if(mWindowUndecodableFrames >= REALIGN_UNDECODABLE_FRAMES && mRealignmentRequestListener != null)
            {
                mRealignmentRequestListener.run();
            }

            mWindowFrames = 0;
            mWindowUndecodableFrames = 0;
        }
    }

    /**
     * Channel processor
     */
    public ChannelProcessor getChannelProcessor()
    {
        return mChannelProcessor;
    }

    /**
     * Current scrambling code, or -1 when not yet detected.
     */
    public int getScramblingCode()
    {
        return mScramblingCode;
    }

    /**
     * Sets the channel frequency, which selects the radio band when the band is configured as automatic.
     * @param frequency in Hertz
     */
    public void setFrequency(long frequency)
    {
        if(mConfig.getBand() == null && frequency > 0)
        {
            mFrameDecoder.setBand(Band.fromFrequency(frequency));
        }

        //A new channel can use a different scrambling code
        mLastScramblingCode = -1;
        resetScramblingCodeDetection();
        mChannelProcessor.reset();
    }

    /**
     * Sets the radio band.
     */
    public void setBand(Band band)
    {
        mFrameDecoder.setBand(band);
    }

    @Override
    public void processFrame(float[] symbols, long timestamp)
    {
        if(mScramblingCode < 0)
        {
            detectScramblingCode(symbols);

            if(mScramblingCode < 0)
            {
                bufferPending(new PendingFrame(symbols.clone(), timestamp));
                return;
            }

            replayPending();
        }

        decode(symbols, timestamp);
    }

    /**
     * Adds an entry to the pending frame buffer, discarding the oldest entry when the buffer is full.
     */
    private void bufferPending(PendingFrame pending)
    {
        if(mPendingFrames.size() >= MAX_PENDING_FRAMES)
        {
            mPendingFrames.removeFirst();
        }

        mPendingFrames.addLast(pending);
    }

    /**
     * Decodes the frames (and sync loss events) that were buffered while the scrambling code was being detected.
     */
    private void replayPending()
    {
        mReplaying = true;

        while(!mPendingFrames.isEmpty())
        {
            PendingFrame pending = mPendingFrames.removeFirst();

            if(pending.symbols() == null)
            {
                mChannelProcessor.syncLost();
            }
            else
            {
                decode(pending.symbols(), pending.timestamp());
            }
        }

        mReplaying = false;
        mConsecutiveInvalidFrames = 0;
    }

    /**
     * Number of frames waiting for the scrambling code to be detected (testing).
     */
    public int getPendingFrameCount()
    {
        return mPendingFrames.size();
    }

    /**
     * Decodes the frame with the current scrambling code and passes it to the channel processor.
     */
    private void decode(float[] symbols, long timestamp)
    {
        Frame frame = mFrameDecoder.decode(symbols, mScramblingCode, true, timestamp);
        boolean repeated = isRepeatedFrame(symbols);

        //A voice frame is validated only by a 3-bit CRC, so a frame that fails as data passes as voice by chance about
        //one time in eight.  When the frame repeats (an idle channel, or a false alignment on one), every repeat passes
        //the same way, so a repeated voice frame is treated as a failed data frame.
        if(frame.isValid() && frame.isVoice() && repeated)
        {
            frame = mFrameDecoder.decodeData(symbols, mScramblingCode, timestamp);
        }

        //Buffered frames being replayed after the lock don't request a realignment or release the lock
        if(!mReplaying)
        {
            updateDecodeRate(frame.isValid());
        }

        if(frame.isValid())
        {
            mConsecutiveInvalidFrames = 0;
        }
        else if(!mReplaying)
        {
            if(mConfig.isAutomaticScramblingCode())
            {
                mConsecutiveInvalidFrames++;

                if(mConsecutiveInvalidFrames >= SCR_UNLOCK_INVALID_FRAMES)
                {
                    resetScramblingCodeDetection();
                }
            }
        }

        if(mFrameListener != null)
        {
            mFrameListener.receive(frame);
        }

        mChannelProcessor.process(frame);
    }

    /**
     * Scores each scrambling code against the frame and locks to a code that leads the others by a margin.
     */
    private void detectScramblingCode(float[] symbols)
    {
        //A repeated frame is a repeat of the same CRC trial.  Repeats still score (channels repeat frames routinely),
        //but only distinct frames count toward the distinct frame requirement for a lock.
        boolean repeated = isRepeatedFrame(symbols);
        mFrameDecoder.findScramblingParameters(symbols, false, mScrValid);

        //A frame that no code decodes (noise, fading or a sync slip) carries no information about the code, so it
        //doesn't penalize the scores, otherwise intermittent reception erases the lead of the correct code.
        boolean anyValid = false;

        for(boolean valid : mScrValid)
        {
            anyValid |= valid;
        }

        //Frames that don't decode with the previously locked code (or with any code, when there is none) suggest a
        //false frame alignment
        updateDecodeRate(mLastScramblingCode >= 0 ? mScrValid[mLastScramblingCode] : anyValid);

        if(!anyValid)
        {
            return;
        }

        int best = -1;
        int bestScore = -1;
        int secondScore = -1;

        for(int scr = 0; scr < mScrScores.length; scr++)
        {
            int score = mScrScores[scr] + (mScrValid[scr] ? 1 : -2);
            score = Math.clamp(score, 0, SCR_SCORE_MAX);
            mScrScores[scr] = score;

            if(score == 0)
            {
                mScrDistinctFrames[scr] = 0;
            }
            else if(mScrValid[scr] && !repeated)
            {
                mScrDistinctFrames[scr]++;
            }

            if(score > bestScore)
            {
                secondScore = bestScore;
                bestScore = score;
                best = scr;
            }
            else if(score > secondScore)
            {
                secondScore = score;
            }
        }

        if(bestScore >= SCR_LOCK_SCORE && bestScore - secondScore >= SCR_LOCK_MARGIN &&
            mScrDistinctFrames[best] >= SCR_LOCK_DISTINCT_FRAMES)
        {
            lock(best);
        }
        else if(mLastScramblingCode >= 0 && isRelockCandidate())
        {
            lock(mLastScramblingCode);
        }
    }

    /**
     * Indicates if the previously locked code leads the other codes by the relock score and margin.
     */
    private boolean isRelockCandidate()
    {
        int score = mScrScores[mLastScramblingCode];
        int other = 0;

        for(int scr = 0; scr < mScrScores.length; scr++)
        {
            if(scr != mLastScramblingCode)
            {
                other = Math.max(other, mScrScores[scr]);
            }
        }

        return score >= SCR_RELOCK_SCORE && score - other >= SCR_RELOCK_MARGIN;
    }

    /**
     * Locks to the scrambling code.
     */
    private void lock(int scramblingCode)
    {
        mScramblingCode = scramblingCode;
        mLastScramblingCode = scramblingCode;
        mConsecutiveInvalidFrames = 0;
    }

    /**
     * Indicates if the hard decisions of the frame data (excluding the synchronization symbols) match one of the
     * recently scored frames, within a tolerance for bit errors.  A frame that isn't a repeat is added to the recent
     * frames.
     */
    private boolean isRepeatedFrame(float[] symbols)
    {
        java.util.Arrays.fill(mFrameBits, 0);

        for(int x = FrameDecoder.SYNC_LENGTH; x < FrameDecoder.FRAME_LENGTH; x++)
        {
            if(symbols[x] > 0)
            {
                int bit = x - FrameDecoder.SYNC_LENGTH;
                mFrameBits[bit >> 6] |= 1L << (bit & 63);
            }
        }

        for(int frame = 0; frame < mRecentFrameCount; frame++)
        {
            int differences = 0;

            for(int word = 0; word < FRAME_WORDS; word++)
            {
                differences += Long.bitCount(mFrameBits[word] ^ mRecentFrames[frame][word]);
            }

            if(differences <= REPEAT_MAX_DIFFERENCES)
            {
                return true;
            }
        }

        System.arraycopy(mFrameBits, 0, mRecentFrames[mRecentFramePointer], 0, FRAME_WORDS);
        mRecentFramePointer = (mRecentFramePointer + 1) % RECENT_FRAME_COUNT;
        mRecentFrameCount = Math.min(mRecentFrameCount + 1, RECENT_FRAME_COUNT);
        return false;
    }

    /**
     * Clears the scrambling code (automatic detection only), the detection scores and the pending frames.
     */
    private void resetScramblingCodeDetection()
    {
        if(mConfig.isAutomaticScramblingCode())
        {
            mScramblingCode = -1;
        }

        mConsecutiveInvalidFrames = 0;
        java.util.Arrays.fill(mScrScores, 0);
        java.util.Arrays.fill(mScrDistinctFrames, 0);
        mRecentFrameCount = 0;
        mRecentFramePointer = 0;
        mPendingFrames.clear();
    }

    @Override
    public void syncLost()
    {
        if(mScramblingCode < 0)
        {
            //Keep the sync loss in order with the pending frames so the block assembly resets at the same point
            if(!mPendingFrames.isEmpty() && mPendingFrames.peekLast().symbols() != null)
            {
                bufferPending(new PendingFrame(null, 0));
            }
        }
        else
        {
            mChannelProcessor.syncLost();
        }
    }

    /**
     * Frame received before the scrambling code was detected, or a sync loss marker when symbols is null.
     */
    private record PendingFrame(float[] symbols, long timestamp)
    {
    }
}
