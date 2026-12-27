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
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.protocol.Protocol;

/**
 * EDACS ProVoice working channel decoder.  Detects the 32-bit sync pattern in the soft symbols and creates a message
 * from each frame.
 *
 * A frame is 772 bits from the start of its sync pattern and a new frame starts every 768 bits.  The decoder searches
 * every symbol for a sync pattern until it finds one, then looks for each following sync pattern only at the expected
 * position, plus or minus one symbol, and with a looser limit.  Looking only at the expected position avoids false
 * syncs in the voice data, and the looser limit keeps a frame whose sync pattern has errors.
 *
 * Sync patterns are matched by soft distance: the sum, over the 32 symbols, of (1 - symbol x pattern bit) / 2, with
 * each symbol clipped to +/-1.  For clean symbols that is the number of bit errors.  Weak symbols add part of an error,
 * which lets a pattern with weak symbols through where hard bit errors would not, without letting more noise through.
 */
public class EDACSProVoiceDecoder extends AbstractEDACSDecoder
{
    private static final int SYNC_LENGTH = 32;
    private static final int FRAME_LENGTH = FrameMessage.FRAME_LENGTH;
    private static final int FRAME_PERIOD = 768;

    /**
     * The most recent symbols are kept in a circular buffer that is longer than a frame and the sync search window
     * that follows it.
     */
    private static final int BUFFER_LENGTH = 1024;

    /**
     * Sync patterns, as symbols of 1 and 3: ProVoice and ProVoice Extended Addressing.  The patterns are from DSD-FME.
     * The inverted patterns are matched by the negative of the soft distance.
     */
    private static final String[] SYNC_PATTERNS = {"13131333111311311133113311331133",
        "31131311331331111133131311311133"};
    private static final float[][] SYNC_PATTERN_SYMBOLS = new float[SYNC_PATTERNS.length][SYNC_LENGTH];

    static
    {
        for(int pattern = 0; pattern < SYNC_PATTERNS.length; pattern++)
        {
            for(int x = 0; x < SYNC_LENGTH; x++)
            {
                SYNC_PATTERN_SYMBOLS[pattern][x] = SYNC_PATTERNS[pattern].charAt(x) == '3' ? 1f : -1f;
            }
        }
    }

    /**
     * Soft distance limits for a sync pattern while searching and at the expected position.  Recordings with injected
     * noise produce no false frames from noise with these limits and 44 to 52 false frames in 4 minutes of noise with
     * limits of 7 and 11.  Soft distance limits of 5 and 9 decoded 3 to 5% more frames than hard bit error limits of
     * 2 and 6, the loosest hard limits without false frames.
     */
    private static final float SYNC_SEARCH_MAXIMUM_DISTANCE = 5;
    private static final float SYNC_TRACKING_MAXIMUM_DISTANCE = 9;
    private static final int SYNC_TRACKING_WINDOW = 1;

    /**
     * Symbols without a frame that end a transmission: 5 frames, or 400 milliseconds, which is shorter than the gap
     * between transmissions on a message trunked channel.
     */
    private static final int SYNC_LOSS_SYMBOLS = FRAME_LENGTH * 5;

    private final int mVoiceMarker;
    private final boolean[] mBits = new boolean[BUFFER_LENGTH];
    private final float[] mSymbols = new float[BUFFER_LENGTH];
    private long mSymbolCount;
    private long mFrameStart;
    private boolean mInverted;
    private boolean mSyncInverted;
    private int mDottingLength;
    private boolean mPreviousBit;
    private int mSymbolsSinceFrame;
    private boolean mSynchronized;
    private boolean mVoiceActive;

    /**
     * Constructs an instance
     * @param voiceMarker that voice frames carry on the system, or FrameMessage.VOICE_MARKER_NONE to treat every
     * frame as voice.
     */
    public EDACSProVoiceDecoder(int voiceMarker)
    {
        //ProVoice is 9600 baud, on wideband and narrowband systems
        super(SignalRate.WIDEBAND);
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
        mSymbolCount = 0;
        mFrameStart = -1;
        mDottingLength = 0;
        mSymbolsSinceFrame = 0;
        mSynchronized = false;
        mVoiceActive = false;
    }

    @Override
    protected void processSymbol(float symbol)
    {
        //This decoder slices a positive deviation as a one bit, as the sync patterns are defined
        boolean bit = symbol >= 0;
        int index = (int)(mSymbolCount % BUFFER_LENGTH);
        mBits[index] = bit;
        mSymbols[index] = Math.clamp(symbol, -1f, 1f);
        mSymbolCount++;

        //Frames stopped arriving: report sync loss, as other decoders do
        if(mSynchronized && ++mSymbolsSinceFrame >= SYNC_LOSS_SYMBOLS)
        {
            mSynchronized = false;
            mVoiceActive = false;
            getMessageListener().receive(new SyncLossMessage(getTimestamp(), mSymbolsSinceFrame,
                Protocol.EDACS));
        }

        //The site ends a transmission with dotting on the working channel
        if(bit == mPreviousBit)
        {
            mDottingLength = 0;
        }
        else if(++mDottingLength >= EndOfTransmission.DOTTING_LENGTH && mVoiceActive)
        {
            mVoiceActive = false;
            mSynchronized = false;
            mFrameStart = -1;
            getMessageListener().receive(new EndOfTransmission(getBits(mSymbolCount - EndOfTransmission.DOTTING_LENGTH,
                EndOfTransmission.DOTTING_LENGTH, false), getTimestamp()));
        }

        mPreviousBit = bit;

        if(mSymbolCount < SYNC_LENGTH)
        {
            return;
        }

        if(mFrameStart < 0)
        {
            if(getSyncDistance(mSymbolCount) <= SYNC_SEARCH_MAXIMUM_DISTANCE)
            {
                mFrameStart = mSymbolCount - SYNC_LENGTH;
                mInverted = mSyncInverted;
            }

            return;
        }

        if(mSymbolCount == mFrameStart + FRAME_LENGTH)
        {
            frame(mFrameStart, mInverted);
        }

        //Once the window around the next expected sync pattern has passed, keep the best position within it
        long expectedSyncEnd = mFrameStart + FRAME_PERIOD + SYNC_LENGTH;

        if(mSymbolCount == expectedSyncEnd + SYNC_TRACKING_WINDOW)
        {
            float bestDistance = Float.MAX_VALUE;
            long bestEnd = -1;
            boolean bestInverted = mInverted;

            //Check the expected position first so that it wins a tie
            for(int offset : new int[]{0, -1, 1})
            {
                if(Math.abs(offset) > SYNC_TRACKING_WINDOW)
                {
                    continue;
                }

                float distance = getSyncDistance(expectedSyncEnd + offset);

                if(distance < bestDistance)
                {
                    bestDistance = distance;
                    bestEnd = expectedSyncEnd + offset;
                    bestInverted = mSyncInverted;
                }
            }

            if(bestDistance <= SYNC_TRACKING_MAXIMUM_DISTANCE)
            {
                mFrameStart = bestEnd - SYNC_LENGTH;
                mInverted = bestInverted;
            }
            else
            {
                mFrameStart = -1;
            }
        }
    }

    /**
     * Calculates the soft distance between the 32 symbols that end before the symbol count and the closest sync
     * pattern.
     * @param end symbol count after the last symbol of the pattern
     * @return distance to the closest pattern.  The polarity of the closest pattern is left in mSyncInverted.
     */
    private float getSyncDistance(long end)
    {
        float best = Float.MAX_VALUE;
        boolean inverted = false;

        for(float[] pattern : SYNC_PATTERN_SYMBOLS)
        {
            float distance = 0;

            for(int x = 0; x < SYNC_LENGTH; x++)
            {
                distance += (1f - pattern[x] * mSymbols[(int)((end - SYNC_LENGTH + x) % BUFFER_LENGTH)]) / 2f;
            }

            if(distance < best)
            {
                best = distance;
                inverted = false;
            }

            if(SYNC_LENGTH - distance < best)
            {
                best = SYNC_LENGTH - distance;
                inverted = true;
            }
        }

        mSyncInverted = inverted;
        return best;
    }

    /**
     * Creates a message from the frame that just completed and sends it.
     * @param start symbol count of the first sync symbol of the frame
     * @param inverted true if the frame has the inverted sync pattern
     */
    private void frame(long start, boolean inverted)
    {
        FrameMessage message = EDACSMessageFactory.createProVoice(getBits(start, FRAME_LENGTH, inverted),
            mVoiceMarker, getTimestamp());
        mSynchronized = true;
        mSymbolsSinceFrame = 0;

        if(message instanceof VoiceMessage)
        {
            mVoiceActive = true;

            //Without a voice marker to check, a frame may be a false sync, so it is not used to measure the carrier
            //offset.
            if(mVoiceMarker != FrameMessage.VOICE_MARKER_NONE)
            {
                messageDecoded();
            }
        }

        getMessageListener().receive(message);
    }

    /**
     * Copies bits from the symbol buffer.
     * @param start symbol count of the first bit
     * @param length in bits
     * @param inverted true to invert the bits
     * @return message with the bits
     */
    private CorrectedBinaryMessage getBits(long start, int length, boolean inverted)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(mBits[(int)((start + x) % BUFFER_LENGTH)] ^ inverted)
            {
                message.set(x);
            }
        }

        return message;
    }
}
