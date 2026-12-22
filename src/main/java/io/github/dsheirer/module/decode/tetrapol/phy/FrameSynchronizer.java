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

package io.github.dsheirer.module.decode.tetrapol.phy;

import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
import io.github.dsheirer.module.decode.tetrapol.Polarity;
import io.github.dsheirer.module.decode.tetrapol.sync.TetrapolSoftSyncDetector;
import io.github.dsheirer.module.decode.tetrapol.sync.TetrapolSoftSyncDetectorFactory;
import io.github.dsheirer.sample.Listener;
import java.nio.ByteBuffer;

/**
 * Detects TETRAPOL frame synchronization in a stream of soft symbols and produces 160-symbol frames.
 *
 * Acquisition uses a soft sync detector that correlates the synchronization symbols of three consecutive frames.  The
 * signal polarity is configured (downlink / direct mode or uplink, PAS 0001-2 7.3) and only correlation peaks of that
 * polarity are accepted, or with automatic detection the sign of the correlation selects the polarity.  On
 * acquisition, the two earlier frames in the detection window are also produced from the symbol
 * history so that no frames are lost.  Once synchronized, a frame is produced every 160 symbols and the frame
 * synchronization symbols are checked for each frame.  Synchronization is lost after several consecutive frames with
 * corrupt synchronization symbols, and while frames are failing the detector can re-acquire a new frame alignment.
 * While the current alignment is tracking but its sync symbols have errors in several consecutive frames, the detector
 * moves to a different alignment whose sync symbols are error free in all three frames of the detection window, so a
 * false alignment that stays within the sync error tolerance (for example on a signal that repeats the same frame)
 * doesn't hold the synchronization indefinitely.
 *
 * Also provides the hard symbol decisions (with polarity correction) as a bitstream for recording.
 */
public class FrameSynchronizer
{
    public static final int FRAME_LENGTH = TetrapolSoftSyncDetector.FRAME_LENGTH;
    /**
     * Acquisition threshold as a fraction of the ideal (noise free) correlation score.
     */
    private static final float ACQUISITION_THRESHOLD = 0.55f * TetrapolSoftSyncDetector.IDEAL_SCORE;
    /**
     * Number of symbols to look beyond a threshold crossing for the correlation peak.
     */
    private static final int PEAK_SEARCH_SYMBOLS = 3;
    /**
     * Maximum hard decision errors in the 7 known synchronization symbols of a frame for a good frame.
     */
    private static final int MAX_SYNC_ERRORS = 2;
    /**
     * Consecutive bad frames that trigger sync loss.
     */
    private static final int MAX_BAD_FRAMES = 6;
    /**
     * Consecutive bad frames after which a re-acquisition at a new alignment is allowed.
     */
    private static final int REACQUIRE_BAD_FRAMES = 2;
    /**
     * Consecutive frames with at least one sync symbol error after which the synchronizer moves to a different
     * alignment that has error free sync symbols in all three frames of the detection window.  A signal that repeats
     * the same frame can produce a false alignment that stays within the sync error tolerance at every frame, which
     * would otherwise hold the synchronization indefinitely.  Random data matches all 21 sync symbols with a probability
     * of 2^-21, so a true alignment that is tracking with occasional errors isn't moved.
     */
    private static final int REALIGN_MARGINAL_FRAMES = 3;
    private static final int HISTORY_LENGTH = 1024;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;
    private static final int BITSTREAM_BUFFER_SIZE = 400;

    private final TetrapolSoftSyncDetector mSyncDetector;
    private final float[] mHistory = new float[HISTORY_LENGTH];
    private final float[] mFrame = new float[FRAME_LENGTH];
    private IFrameListener mFrameListener;
    private BinaryToByteBufferAssembler mBitstreamAssembler;
    private long mSymbolCounter;
    private long mNextFrameStart;
    private boolean mSynchronized;
    private boolean mInverted;
    private Polarity mPolarity = Polarity.DOWNLINK;
    private int mBadFrameCount;
    private int mGoodFrameCount;
    private long mTimestamp;
    //Consecutive frames at the current alignment with at least one sync symbol error
    private int mMarginalFrameCount;
    //Symbol index until which a requested move to another error free alignment is allowed
    private long mRealignRequestEnd;
    //Peak search candidate
    private boolean mCandidateActive;
    private float mCandidateScore;
    private long mCandidateIndex;

    /**
     * Constructs an instance
     * @param frameListener to receive frames
     */
    public FrameSynchronizer(IFrameListener frameListener)
    {
        mFrameListener = frameListener;
        mSyncDetector = TetrapolSoftSyncDetectorFactory.getDetector();
    }

    /**
     * Sets the frame listener
     */
    public void setFrameListener(IFrameListener listener)
    {
        mFrameListener = listener;
    }

    /**
     * Current timestamp to assign to frames
     */
    public void setTimestamp(long timestamp)
    {
        mTimestamp = timestamp;
    }

    /**
     * Indicates if the synchronizer is currently frame synchronized.
     */
    public boolean isSynchronized()
    {
        return mSynchronized;
    }

    /**
     * Indicates if the detected signal polarity is inverted.
     */
    public boolean isInverted()
    {
        return mInverted;
    }

    /**
     * Sets the signal polarity.  With a fixed polarity only correlation peaks of that polarity are accepted, and with
     * automatic detection the sign of the correlation selects the polarity.  A change of the polarity resets the
     * synchronization.
     */
    public void setPolarity(Polarity polarity)
    {
        Polarity updated = polarity != null ? polarity : Polarity.DOWNLINK;

        if(updated != mPolarity)
        {
            mPolarity = updated;
            reset();
        }

        if(!mPolarity.isAutomatic())
        {
            mInverted = mPolarity.isInvertedSymbols();
        }
    }

    /**
     * Configured signal polarity
     */
    public Polarity getPolarity()
    {
        return mPolarity;
    }

    /**
     * Correlation score in the configured polarity: the magnitude for automatic detection, or the score with the
     * configured polarity applied, which is negative for a peak of the opposite polarity.
     */
    private float getPolarityScore(float score)
    {
        if(mPolarity.isAutomatic())
        {
            return Math.abs(score);
        }

        return mPolarity.isInvertedSymbols() ? -score : score;
    }

    /**
     * Polarity of an acquisition at the correlation score: the sign of the score for automatic detection, otherwise
     * the configured polarity.
     */
    private boolean isInverted(float score)
    {
        return mPolarity.isAutomatic() ? score < 0 : mPolarity.isInvertedSymbols();
    }

    /**
     * Requests a move to a different alignment with error free sync symbols, for use when the frames at the current
     * alignment persistently fail to decode.  A signal that repeats the same frame can contain the sync symbols at more
     * than one position, and the sync symbols alone can't identify the true alignment.  The request is open for one
     * frame, which covers every alignment, and has no effect when no other error free alignment exists.  Repeated
     * requests step through the available alignments.
     */
    public void requestRealignment()
    {
        if(mSynchronized)
        {
            mRealignRequestEnd = mSymbolCounter + FRAME_LENGTH;
        }
    }

    /**
     * Count of consecutive frames with good synchronization symbols.
     */
    public int getGoodFrameCount()
    {
        return mGoodFrameCount;
    }

    /**
     * Processes the next soft symbol.
     * @param symbol soft value, normalized to approximately +/- 1.0 with positive as a 1 (before polarity correction).
     */
    public void process(float symbol)
    {
        mHistory[(int)(mSymbolCounter & HISTORY_MASK)] = symbol;
        float score = mSyncDetector.process(symbol);

        if(mBitstreamAssembler != null)
        {
            mBitstreamAssembler.process((symbol > 0) ^ mInverted);
        }

        //Acquisition and re-acquisition
        if(!mSynchronized || mBadFrameCount >= REACQUIRE_BAD_FRAMES)
        {
            float magnitude = getPolarityScore(score);

            if(mCandidateActive)
            {
                if(magnitude > getPolarityScore(mCandidateScore))
                {
                    mCandidateScore = score;
                    mCandidateIndex = mSymbolCounter;
                }

                if(mSymbolCounter - mCandidateIndex >= PEAK_SEARCH_SYMBOLS)
                {
                    mCandidateActive = false;
                    acquire(mCandidateIndex, isInverted(mCandidateScore));
                }
            }
            else if(magnitude > ACQUISITION_THRESHOLD)
            {
                mCandidateActive = true;
                mCandidateScore = score;
                mCandidateIndex = mSymbolCounter;
            }
        }
        else
        {
            mCandidateActive = false;

            //Move from a marginal alignment, or on request from an alignment whose frames don't decode, to a different
            //alignment with error free sync symbols
            boolean realign = mMarginalFrameCount >= REALIGN_MARGINAL_FRAMES || mSymbolCounter < mRealignRequestEnd;

            if(realign && getPolarityScore(score) > ACQUISITION_THRESHOLD &&
                isErrorFreeAlignment(mSymbolCounter, isInverted(score)))
            {
                acquire(mSymbolCounter, isInverted(score));
            }
        }

        //Frame production
        if(mSynchronized && mSymbolCounter == mNextFrameStart + FRAME_LENGTH - 1)
        {
            produceFrame(mNextFrameStart, true);
            mNextFrameStart += FRAME_LENGTH;
        }

        mSymbolCounter++;
    }

    /**
     * Acquires frame synchronization where the detection index is the final synchronization symbol of the most recent
     * frame in the detection window.
     */
    private void acquire(long detectionIndex, boolean inverted)
    {
        long newestFrameStart = detectionIndex - (TetrapolSoftSyncDetector.SYNC_LENGTH - 1);

        //Ignore a re-acquisition that is aligned with the current frame alignment
        if(mSynchronized && Math.floorMod(newestFrameStart - mNextFrameStart, FRAME_LENGTH) == 0 &&
            inverted == mInverted)
        {
            return;
        }

        mInverted = inverted;
        mSynchronized = true;
        mBadFrameCount = 0;
        mGoodFrameCount = 0;
        mMarginalFrameCount = 0;
        mRealignRequestEnd = 0;

        //Produce the earlier frames from the detection window from the history
        for(int frame = TetrapolSoftSyncDetector.FRAME_COUNT - 1; frame >= 1; frame--)
        {
            long start = newestFrameStart - (long)frame * FRAME_LENGTH;

            if(start >= 0 && mSymbolCounter - start < HISTORY_LENGTH)
            {
                produceFrame(start, false);
            }
        }

        mNextFrameStart = newestFrameStart;

        //Catch up on any frames that are already complete (only when the peak search spans more than a frame)
        while(mNextFrameStart + FRAME_LENGTH - 1 < mSymbolCounter)
        {
            produceFrame(mNextFrameStart, false);
            mNextFrameStart += FRAME_LENGTH;
        }
    }

    /**
     * Indicates if the sync symbols (1 - 7) of all frames in the detection window ending at the index are error free.
     * @param index of the final synchronization symbol of the most recent frame
     * @param inverted polarity
     */
    private boolean isErrorFreeAlignment(long index, boolean inverted)
    {
        long newestFrameStart = index - (TetrapolSoftSyncDetector.SYNC_LENGTH - 1);

        for(int frame = 0; frame < TetrapolSoftSyncDetector.FRAME_COUNT; frame++)
        {
            long start = newestFrameStart - (long)frame * FRAME_LENGTH;

            if(start < 0 || mSymbolCounter - start >= HISTORY_LENGTH)
            {
                return false;
            }

            for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
            {
                boolean one = (mHistory[(int)((start + x) & HISTORY_MASK)] > 0) ^ inverted;

                if(one != TetrapolSoftSyncDetector.SYNC_SYMBOLS[x])
                {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * Extracts the frame from the symbol history, checks the sync symbols and sends it to the frame listener.
     * @param start symbol index of the frame
     * @param checkSync to update the sync tracking state
     */
    private void produceFrame(long start, boolean checkSync)
    {
        int errors = 0;

        for(int x = 0; x < FRAME_LENGTH; x++)
        {
            float value = mHistory[(int)((start + x) & HISTORY_MASK)];
            mFrame[x] = mInverted ? -value : value;
        }

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            if((mFrame[x] > 0) != TetrapolSoftSyncDetector.SYNC_SYMBOLS[x])
            {
                errors++;
            }
        }

        if(checkSync)
        {
            mMarginalFrameCount = errors > 0 ? mMarginalFrameCount + 1 : 0;

            if(errors <= MAX_SYNC_ERRORS)
            {
                mBadFrameCount = 0;
                mGoodFrameCount++;
            }
            else
            {
                mBadFrameCount++;
                mGoodFrameCount = 0;

                if(mBadFrameCount >= MAX_BAD_FRAMES)
                {
                    mSynchronized = false;
                    mBadFrameCount = 0;

                    if(mFrameListener != null)
                    {
                        mFrameListener.syncLost();
                    }

                    return;
                }
            }
        }

        if(mFrameListener != null)
        {
            mFrameListener.processFrame(mFrame, mTimestamp);
        }
    }

    /**
     * Resets the synchronization state, for example after a frequency change.
     */
    public void reset()
    {
        if(mSynchronized && mFrameListener != null)
        {
            mFrameListener.syncLost();
        }

        mSynchronized = false;
        mCandidateActive = false;
        mBadFrameCount = 0;
        mGoodFrameCount = 0;
        mSyncDetector.reset();
    }

    /**
     * Registers a listener to receive bitstream buffers for recording.
     */
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        if(listener == null)
        {
            if(mBitstreamAssembler != null)
            {
                mBitstreamAssembler.removeBufferListener(null);
                mBitstreamAssembler = null;
            }

            return;
        }

        if(mBitstreamAssembler == null)
        {
            mBitstreamAssembler = new BinaryToByteBufferAssembler(BITSTREAM_BUFFER_SIZE);
        }

        mBitstreamAssembler.setBufferListener(listener);
    }

    /**
     * Indicates if a bitstream listener is registered.
     */
    public boolean hasBufferListener()
    {
        return mBitstreamAssembler != null && mBitstreamAssembler.hasBufferListeners();
    }

    /**
     * Flushes any partial bitstream buffer.
     */
    public void dispose()
    {
        if(mBitstreamAssembler != null)
        {
            mBitstreamAssembler.flush();
        }
    }
}
