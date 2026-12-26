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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessage;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessageFactory;
import io.github.dsheirer.module.decode.moto.message.OswQueue;
import io.github.dsheirer.module.decode.moto.message.OutboundSignallingWord;
import io.github.dsheirer.sample.Listener;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Motorola Type II control channel symbol processor.  Frames the outbound signalling words (OSW) in matched filtered
 * demodulated samples at 36 kHz, or 10 samples per symbol, decodes them from soft symbols and assembles the words into
 * messages.
 *
 * The symbol timing is not recovered.  Each sample is the end of a symbol period, and a word is framed at any sample
 * where the sync pattern precedes and follows a frame, which tests every sample phase.  The control channel sends
 * words back to back, so once a word is decoded the next is expected one word later: a flywheel decodes the frame at
 * the sample phase that passes the checksum near the expected place, without testing the sync patterns, and continues
 * for a few words without a valid word.  Words don't always follow each other exactly: the control channel can send a
 * word a few symbols early, which the search for sync patterns finds while the flywheel is running.
 *
 * The frame is decoded from soft symbols with a Viterbi decoder.  The more bits a decoder corrects, the more likely
 * it is that noise passes the 10-bit checksum, so a word is limited in the bits it can correct: few for a word framed
 * by sync patterns that can have bit errors, and more for a word at the place that the flywheel expects.
 */
public class MotorolaTypeIISymbolProcessor
{
    private static final int SAMPLES_PER_SYMBOL = MotorolaTypeIIDecoder.SAMPLES_PER_SYMBOL;
    private static final int SYNC = 0xAC;
    private static final int SYNC_LENGTH = 8;

    /**
     * Symbols in a word: the sync pattern and the frame
     */
    private static final int WORD_SYMBOLS = SYNC_LENGTH + OutboundSignallingWord.FRAME_LENGTH;
    private static final int WORD_SAMPLES = WORD_SYMBOLS * SAMPLES_PER_SYMBOL;

    /**
     * Symbols of a word and of the sync pattern of the next word that follows it
     */
    private static final int FRAMED_SYMBOLS = WORD_SYMBOLS + SYNC_LENGTH;
    private static final int HISTORY_LENGTH = 1024;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;

    /**
     * Bit errors allowed in the 16 bits of the sync patterns either side of a frame, to try decoding it.
     */
    private static final int SYNC_BIT_ERRORS = 2;

    /**
     * Bits that the decoder can correct in a word that is framed by sync patterns.  With more, noise alone produces
     * words that pass the checksum.
     */
    private static final int SYNC_CORRECTED_BITS = 6;

    /**
     * Words that the flywheel continues without a valid word
     */
    private static final int FLYWHEEL_WORDS = 5;

    /**
     * Samples either side of the expected end of a word that the flywheel tries.  It is less than half a symbol, so
     * that the flywheel can't decode a word one symbol from its place.
     */
    private static final int FLYWHEEL_SEARCH = 4;

    /**
     * Bits that the decoder can correct in a word that is where the flywheel expects it
     */
    private static final int FLYWHEEL_CORRECTED_BITS = 10;

    /**
     * Soft symbols are scaled to the mean symbol level and limited, so that a click of noise can't outweigh the other
     * symbols of the word.
     */
    private static final float SOFT_SYMBOL_LIMIT = 2.0f;

    /**
     * The carrier offset tracker follows the mean of the demodulated samples, and the level tracker the mean symbol
     * level.  Both are slow against the symbol rate so that they don't follow the data.
     */
    private static final double OFFSET_TRACKER_GAIN = 0.00025;
    private static final float LEVEL_TRACKER_GAIN = 0.00025f;

    private final MotorolaTypeIIDecoder mDecoder;
    private final Listener<IMessage> mMessageListener;
    private final Bandplan mBandplan;
    private final float[] mHistory = new float[HISTORY_LENGTH];
    private final float[] mSoftSymbols = new float[OutboundSignallingWord.FRAME_LENGTH];
    private final OswQueue mQueue = new OswQueue();
    private final AtomicBoolean mFrequencyChanged = new AtomicBoolean();
    private double mOffset;
    private float mLevel;
    private long mSampleCount;
    private long mFramingStart;
    private long mWordSampleCount;
    private long mLastWordSampleCount;
    private long mExpectedSampleCount;
    private int mFlywheelMissedCount;
    private int mMissedWordCount;
    private int mActivePhase;

    /**
     * Constructs an instance
     * @param decoder to receive the symbols of the sample phase that is producing words
     * @param messageListener to receive the messages
     * @param bandplan of the system
     */
    public MotorolaTypeIISymbolProcessor(MotorolaTypeIIDecoder decoder, Listener<IMessage> messageListener,
                                         Bandplan bandplan)
    {
        mDecoder = decoder;
        mMessageListener = messageListener;
        mBandplan = bandplan;
        reset();
    }

    /**
     * Resets this processor, for example when the sample rate of the source changes.
     */
    public void reset()
    {
        mSampleCount = 0;
        resetFraming();
        mQueue.clear();
        mOffset = 0;
        mLevel = 0;
        mWordSampleCount = 0;
        mMissedWordCount = 0;
        mActivePhase = 0;
    }

    /**
     * Discards the symbols that are being collected and stops the flywheel.
     */
    private void resetFraming()
    {
        mFramingStart = mSampleCount;
        mLastWordSampleCount = Long.MIN_VALUE / 2;
        mExpectedSampleCount = -1;
        mFlywheelMissedCount = 0;
    }

    /**
     * Indicates that the frequency of the source changed, for example when the channel rotates to another control
     * channel frequency.  A word that is being received is discarded, and a message is not assembled from words
     * received either side of the change.  This method can be called from another thread: the change is applied
     * with the next samples, on the thread that processes samples.
     */
    public void frequencyChanged()
    {
        mFrequencyChanged.set(true);
    }

    /**
     * Processes matched filtered demodulated samples at 36 kHz.  Each sample is the mean of the symbol period that
     * ends at the sample.
     * @param samples to process
     */
    public void process(float[] samples)
    {
        if(mFrequencyChanged.getAndSet(false))
        {
            resetFraming();
            process(OutboundSignallingWord.MISSED);
        }

        for(float sample : samples)
        {
            mOffset += OFFSET_TRACKER_GAIN * (sample - mOffset);
            float symbol = (float)(sample - mOffset);
            mHistory[(int)(mSampleCount & HISTORY_MASK)] = symbol;
            mLevel += LEVEL_TRACKER_GAIN * (Math.abs(symbol) - mLevel);

            if(mSampleCount % SAMPLES_PER_SYMBOL == mActivePhase)
            {
                //A positive frequency deviation is a one bit
                mDecoder.symbol(symbol >= 0, sample);
            }

            if(mSampleCount - mFramingStart >= FRAMED_SYMBOLS * SAMPLES_PER_SYMBOL)
            {
                frame();

                if(mExpectedSampleCount >= 0 && mSampleCount == mExpectedSampleCount + FLYWHEEL_SEARCH)
                {
                    flywheel();
                }
            }

            if(mSampleCount - mWordSampleCount > WORD_SAMPLES + WORD_SAMPLES / 2)
            {
                //No word was decoded in the time of this word.  Once the queue holds nothing but markers there is
                //nothing left in it to process.
                mWordSampleCount += WORD_SAMPLES;

                if(mMissedWordCount < MotorolaTypeIIMessageFactory.WORDS_REQUIRED)
                {
                    mMissedWordCount++;
                    process(OutboundSignallingWord.MISSED);
                }
            }

            mSampleCount++;
        }
    }

    /**
     * Soft symbol of a word and the sync pattern that follows it.
     * @param end sample count of the last symbol of the sync pattern that follows the word
     * @param index of the symbol: 0-7 is the sync pattern of the word, then the frame and the sync pattern after it
     */
    private float getSymbol(long end, int index)
    {
        return mHistory[(int)((end - (long)(FRAMED_SYMBOLS - 1 - index) * SAMPLES_PER_SYMBOL) & HISTORY_MASK)];
    }

    /**
     * Bit errors in the sync patterns either side of the frame of a word.
     * @param end sample count of the last symbol of the sync pattern that follows the word
     */
    private int getSyncBitErrors(long end)
    {
        int leading = 0;
        int trailing = 0;

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            leading = (leading << 1) | (getSymbol(end, x) >= 0 ? 1 : 0);
            trailing = (trailing << 1) | (getSymbol(end, WORD_SYMBOLS + x) >= 0 ? 1 : 0);
        }

        return Integer.bitCount(leading ^ SYNC) + Integer.bitCount(trailing ^ SYNC);
    }

    /**
     * Decodes the frame of the word that ends at the current sample, if sync patterns are either side of it.
     *
     * The first sample phase to frame a valid word is early: adjacent sample phases frame the same word, and the
     * middle of the symbols is a few samples later.  The flywheel decodes the word at the best of the sample phases
     * from this one on, so a word that is framed here starts the flywheel, and nothing is framed while the flywheel
     * is trying the sample phases around the place where it expects a word.
     */
    private void frame()
    {
        if(mSampleCount - mLastWordSampleCount <= WORD_SAMPLES / 2 ||
            (mExpectedSampleCount >= 0 && mSampleCount >= mExpectedSampleCount - FLYWHEEL_SEARCH) ||
            getSyncBitErrors(mSampleCount) > SYNC_BIT_ERRORS)
        {
            return;
        }

        OutboundSignallingWord word = decode(mSampleCount);

        if(word.isValid() && word.getMessage().getCorrectedBitCount() <= SYNC_CORRECTED_BITS)
        {
            mExpectedSampleCount = mSampleCount + FLYWHEEL_SEARCH;
        }
    }

    /**
     * Decodes the frame at the sample phase near the place that the flywheel expects that passes the checksum with
     * the fewest corrected bits.  Of the sample phases with the fewest, the one with the strongest symbols is nearest
     * the middle of the symbols: without noise, every phase that the flywheel tries can pass with no bits corrected.
     */
    private void flywheel()
    {
        OutboundSignallingWord best = null;
        long bestEnd = 0;
        float bestStrength = 0;

        for(int x = -FLYWHEEL_SEARCH; x <= FLYWHEEL_SEARCH; x++)
        {
            long end = mExpectedSampleCount + x;
            OutboundSignallingWord word = decode(end);

            if(word.isValid() && word.getMessage().getCorrectedBitCount() <= FLYWHEEL_CORRECTED_BITS)
            {
                float strength = 0;

                for(float symbol : mSoftSymbols)
                {
                    strength += Math.abs(symbol);
                }

                int corrected = word.getMessage().getCorrectedBitCount();

                if(best == null || corrected < best.getMessage().getCorrectedBitCount() ||
                    (corrected == best.getMessage().getCorrectedBitCount() && strength > bestStrength))
                {
                    best = word;
                    bestEnd = end;
                    bestStrength = strength;
                }
            }
        }

        if(best != null)
        {
            wordDecoded(bestEnd, best);
        }
        else if(++mFlywheelMissedCount > FLYWHEEL_WORDS)
        {
            mExpectedSampleCount = -1;
        }
        else
        {
            mExpectedSampleCount += WORD_SAMPLES;
        }
    }

    /**
     * Decodes the frame of a word from soft symbols.
     * @param end sample count of the last symbol of the sync pattern that follows the word
     */
    private OutboundSignallingWord decode(long end)
    {
        float scale = mLevel > 0 ? 1.0f / mLevel : 1.0f;

        for(int x = 0; x < mSoftSymbols.length; x++)
        {
            mSoftSymbols[x] = Math.clamp(getSymbol(end, SYNC_LENGTH + x) * scale, -SOFT_SYMBOL_LIMIT,
                SOFT_SYMBOL_LIMIT);
        }

        return OutboundSignallingWord.decode(mSoftSymbols);
    }

    /**
     * Processes a valid word and starts the flywheel for the next word.
     * @param end sample count of the last symbol of the sync pattern that follows the word
     * @param word that is valid
     */
    private void wordDecoded(long end, OutboundSignallingWord word)
    {
        mLastWordSampleCount = end;
        mWordSampleCount = end;
        mMissedWordCount = 0;
        mExpectedSampleCount = end + WORD_SAMPLES;
        mFlywheelMissedCount = 0;
        mActivePhase = (int)(end % SAMPLES_PER_SYMBOL);
        mDecoder.wordDecoded();
        process(word);
    }

    /**
     * Adds the word to the queue and sends the message that the queue then produces, if any.
     * @param word received, or the missed word marker
     */
    private void process(OutboundSignallingWord word)
    {
        mQueue.add(word);
        MotorolaTypeIIMessage message = MotorolaTypeIIMessageFactory.create(mQueue, mBandplan,
            System.currentTimeMillis());

        if(message != null)
        {
            mMessageListener.receive(message);
        }
    }
}
