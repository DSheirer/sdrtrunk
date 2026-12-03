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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.protocol.Protocol;

/**
 * EDACS ProVoice working channel decoder.  Slices demodulated samples at 48 kHz, or 5 samples per symbol, into
 * symbols, detects the 32-bit sync pattern and creates a message from each frame.
 *
 * The symbol timing is not recovered.  A working channel starts on an arbitrary sample and the symbol clock can drift
 * during a transmission, so a framer runs on each of the 5 sample phases.  The phases near the center of the symbol
 * decode the same frame within 5 samples of each other and the frame from the best of them is sent.
 */
public class EDACSProVoiceDecoder extends AbstractEDACSDecoder
{
    private static final int PHASES = SAMPLES_PER_SYMBOL;
    private static final int SYNC_LENGTH = 32;
    private static final int FRAME_LENGTH = FrameMessage.FRAME_LENGTH;

    /**
     * Each phase keeps its most recent symbols in a circular buffer that is longer than a frame.
     */
    private static final int BUFFER_LENGTH = FRAME_LENGTH + 80;

    /**
     * Sync patterns, as symbols of 1 and 3: ProVoice, inverted ProVoice, ProVoice Extended Addressing and inverted
     * ProVoice Extended Addressing.  The patterns are from DSD-FME.
     */
    private static final String[] SYNC_PATTERNS = {"13131333111311311133113311331133",
        "31313111333133133311331133113311", "31131311331331111133131311311133", "13313133113113333311313133133311"};
    private static final boolean[][] SYNC_PATTERN_BITS = new boolean[SYNC_PATTERNS.length][SYNC_LENGTH];

    static
    {
        for(int pattern = 0; pattern < SYNC_PATTERNS.length; pattern++)
        {
            for(int x = 0; x < SYNC_LENGTH; x++)
            {
                SYNC_PATTERN_BITS[pattern][x] = SYNC_PATTERNS[pattern].charAt(x) == '3';
            }
        }
    }

    /**
     * Bit errors allowed in the sync pattern.  With an exact match, one wrong sync bit discards an 80 millisecond
     * voice frame that the vocoder's error correction could have used.  The patterns differ from each other in at
     * least 11 bits, so a match within this limit is unambiguous.
     */
    private static final int SYNC_MAXIMUM_BIT_ERRORS = 2;

    /**
     * Symbols without a frame that end a transmission: 5 frames, or 400 milliseconds, which is shorter than the gap
     * between transmissions on a message trunked channel.
     */
    private static final int SYNC_LOSS_SYMBOLS = FRAME_LENGTH * 5;

    /**
     * A framer does not look for sync while it is reading a frame, so its frames are never closer together than this.
     * With 5 framers the same limit is applied across all of them after a voice frame, so that a false sync on another
     * phase cannot follow it.
     */
    private static final int MINIMUM_FRAME_SPACING_SAMPLES = (FRAME_LENGTH - SYNC_LENGTH) * PHASES;

    private final int mVoiceMarker;
    private final boolean[][] mBuffer = new boolean[PHASES][BUFFER_LENGTH];
    private final long[] mBitCount = new long[PHASES];
    private final int[] mFrameBitsRemaining = new int[PHASES];
    private final float[] mEyeOpening = new float[PHASES];
    private final boolean[] mPreviousBit = new boolean[PHASES];
    private final int[] mDottingLength = new int[PHASES];
    private final float[] mSymbolSamples = new float[PHASES];
    private int mPhase;
    private int mActivePhase;
    private long mSampleCount;
    private long mVoiceFrameSampleCount;
    private int mSymbolsSinceFrame;
    private boolean mSynchronized;
    private boolean mVoiceActive;
    private double mOffset;
    private FrameMessage mCandidate;
    private float mCandidateEyeOpening;
    private int mCandidatePhase;
    private int mCandidateSamplesRemaining;

    /**
     * Constructs an instance
     * @param voiceMarker that voice frames carry on the system, or FrameMessage.VOICE_MARKER_NONE to treat every
     * frame as voice.
     */
    public EDACSProVoiceDecoder(int voiceMarker)
    {
        mVoiceMarker = voiceMarker;
        resetSymbolProcessing();
    }

    @Override
    public String getProtocolDescription()
    {
        return "EDACS ProVoice";
    }

    @Override
    protected void resetSymbolProcessing()
    {
        for(int phase = 0; phase < PHASES; phase++)
        {
            mBitCount[phase] = 0;
            mFrameBitsRemaining[phase] = 0;
            mEyeOpening[phase] = 0;
            mPreviousBit[phase] = false;
            mDottingLength[phase] = 0;
            mSymbolSamples[phase] = 0;
        }

        mPhase = 0;
        mActivePhase = 0;
        mSampleCount = 0;
        mVoiceFrameSampleCount = -MINIMUM_FRAME_SPACING_SAMPLES;
        mSymbolsSinceFrame = 0;
        mSynchronized = false;
        mVoiceActive = false;
        mOffset = 0.0;
        mCandidate = null;
    }

    @Override
    public void process(float[] samples)
    {
        for(float sample : samples)
        {
            mOffset = trackCarrierOffset(mOffset, sample);

            //Each sample is the next symbol for one of the 5 phase framers
            int phase = mPhase;
            mPhase = (mPhase + 1) % PHASES;
            mSampleCount++;

            //Slice on the sum of the last 5 samples, one whole symbol.  The framer on the phase where that window
            //lines up with the symbol has the widest eye opening.
            mSymbolSamples[phase] = sample - (float)mOffset;
            float sum = 0;

            for(float symbolSample : mSymbolSamples)
            {
                sum += symbolSample;
            }

            boolean bit = sum >= 0;

            //A negative frequency deviation is a one bit in the demodulated bit stream, as on the control channel
            if(phase == mActivePhase)
            {
                symbol(!bit, bit, sum / PHASES + (float)mOffset);
            }

            //Frames stopped arriving: report sync loss, as other decoders do.  Counted once per symbol.
            if(phase == 0 && mSynchronized && ++mSymbolsSinceFrame >= SYNC_LOSS_SYMBOLS)
            {
                mSynchronized = false;
                mVoiceActive = false;
                getMessageListener().receive(new SyncLossMessage(System.currentTimeMillis(), mSymbolsSinceFrame,
                    Protocol.EDACS));
            }

            mBuffer[phase][(int)(mBitCount[phase] % BUFFER_LENGTH)] = bit;
            mBitCount[phase]++;
            mEyeOpening[phase] += Math.abs(sum);

            //The site ends a transmission with dotting on the working channel
            if(bit == mPreviousBit[phase])
            {
                mDottingLength[phase] = 0;
            }
            else if(++mDottingLength[phase] >= EndOfTransmission.DOTTING_LENGTH && mVoiceActive)
            {
                mVoiceActive = false;
                mSynchronized = false;
                getMessageListener().receive(new EndOfTransmission(getBits(phase, mBitCount[phase] -
                    EndOfTransmission.DOTTING_LENGTH, EndOfTransmission.DOTTING_LENGTH, false),
                    System.currentTimeMillis()));
            }

            mPreviousBit[phase] = bit;

            if(mFrameBitsRemaining[phase] > 0 && --mFrameBitsRemaining[phase] == 0)
            {
                frame(phase);
            }

            if(mFrameBitsRemaining[phase] == 0 && mBitCount[phase] >= SYNC_LENGTH &&
                getSyncPattern(phase, mBitCount[phase] - SYNC_LENGTH) >= 0)
            {
                mFrameBitsRemaining[phase] = FRAME_LENGTH - SYNC_LENGTH;
                mEyeOpening[phase] = 0f;
            }

            if(mCandidate != null && --mCandidateSamplesRemaining <= 0)
            {
                FrameMessage message = mCandidate;
                mCandidate = null;
                mActivePhase = mCandidatePhase;
                mSynchronized = true;
                mSymbolsSinceFrame = 0;

                //Only a voice frame holds off the frames that follow it.  A frame without the voice marker can be a
                //false sync part way through a voice frame, and holding off after it would discard the voice frame
                //that completes a few milliseconds later.
                if(message instanceof VoiceMessage)
                {
                    mVoiceFrameSampleCount = mSampleCount;
                    mVoiceActive = true;

                    //Without a voice marker to check, a frame may be a false sync, so it is not used to measure
                    //the carrier offset.
                    if(mVoiceMarker != FrameMessage.VOICE_MARKER_NONE)
                    {
                        messageDecoded();
                    }
                }

                getMessageListener().receive(message);
            }
        }
    }

    /**
     * Creates a message from the frame that just completed on the phase and keeps it as the candidate to send, unless
     * another phase has already offered a better candidate for the same frame.
     * @param phase with the completed frame
     */
    private void frame(int phase)
    {
        if(mCandidate == null && mSampleCount - mVoiceFrameSampleCount < MINIMUM_FRAME_SPACING_SAMPLES)
        {
            return;
        }

        long start = mBitCount[phase] - FRAME_LENGTH;

        if(start < 0)
        {
            return;
        }

        int pattern = getSyncPattern(phase, start);

        if(pattern < 0)
        {
            return;
        }

        //This decoder slices a positive deviation as a one bit, which is the inverse of the bit values that the sync
        //patterns are defined with.  A frame that matches pattern 1 or 3 here has the polarity that needs correcting.
        boolean inverted = (pattern == 1 || pattern == 3);
        FrameMessage message = EDACSMessageFactory.createProVoice(getBits(phase, start, FRAME_LENGTH,
            inverted), mVoiceMarker, System.currentTimeMillis());

        //A voice frame beats a frame without the voice marker, whatever the eye opening: the widest eye opening is
        //only an estimate of the best phase and the marker is a check on the bits themselves.
        boolean voice = message instanceof VoiceMessage;
        boolean candidateVoice = mCandidate instanceof VoiceMessage;

        if(mCandidate == null)
        {
            mCandidateSamplesRemaining = PHASES;
        }
        else if(!((voice && !candidateVoice) || (voice == candidateVoice && mEyeOpening[phase] > mCandidateEyeOpening)))
        {
            return;
        }

        mCandidate = message;
        mCandidateEyeOpening = mEyeOpening[phase];
        mCandidatePhase = phase;
    }

    /**
     * Copies bits from a phase's symbol buffer.
     * @param phase of the buffer
     * @param start bit count of the first bit
     * @param length in bits
     * @param inverted true to invert the bits
     * @return message with the bits
     */
    private CorrectedBinaryMessage getBits(int phase, long start, int length, boolean inverted)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(mBuffer[phase][(int)((start + x) % BUFFER_LENGTH)] ^ inverted)
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * Finds the sync pattern that matches the 32 bits that start at the bit count with the fewest bit errors.
     * @param phase of the buffer
     * @param start bit count of the first sync bit
     * @return index of the pattern, or -1 if none matches within the bit error limit
     */
    private int getSyncPattern(int phase, long start)
    {
        int best = -1;
        int bestErrors = SYNC_MAXIMUM_BIT_ERRORS + 1;

        for(int pattern = 0; pattern < SYNC_PATTERN_BITS.length; pattern++)
        {
            int errors = 0;

            for(int x = 0; x < SYNC_LENGTH && errors < bestErrors; x++)
            {
                if(mBuffer[phase][(int)((start + x) % BUFFER_LENGTH)] != SYNC_PATTERN_BITS[pattern][x])
                {
                    errors++;
                }
            }

            if(errors < bestErrors)
            {
                bestErrors = errors;
                best = pattern;
            }
        }

        return best;
    }
}
