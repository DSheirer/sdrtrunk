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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessage;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessageFactory;
import io.github.dsheirer.module.decode.moto.message.OswQueue;
import io.github.dsheirer.module.decode.moto.message.OutboundSignallingWord;
import io.github.dsheirer.sample.Listener;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Motorola Type II control channel symbol processor.  Slices demodulated samples at 18 kHz, or 5 samples per symbol,
 * into symbols, frames the outbound signalling words (OSW) and assembles the words into messages.
 *
 * The symbol timing is not recovered.  A message framer runs on each of the 5 sample phases and each word is taken
 * once, from whichever phase decodes it first.  A single fixed phase drifts against the symbol clock of the
 * transmitter and loses the control channel each time the sampling point crosses the symbol edges.
 */
public class MotorolaTypeIISymbolProcessor
{
    private static final int PHASES = MotorolaTypeIIDecoder.SAMPLES_PER_SYMBOL;

    /**
     * Samples in a word: the sync pattern and the frame.  The control channel sends words back to back.
     */
    private static final int WORD_SAMPLES = (8 + OutboundSignallingWord.FRAME_LENGTH) * PHASES;

    /**
     * The carrier offset tracker follows the mean of the demodulated samples.  It is slow against the symbol rate so
     * that it does not follow the data.
     */
    private static final double OFFSET_TRACKER_GAIN = 0.0005;

    private final MotorolaTypeIIDecoder mDecoder;
    private final Listener<IMessage> mMessageListener;
    private final Bandplan mBandplan;
    private final MotorolaTypeIIMessageFramer[] mMessageFramers = new MotorolaTypeIIMessageFramer[PHASES];
    private final float[] mSymbolWindow = new float[PHASES];
    private final OswQueue mQueue = new OswQueue();
    private int mSymbolWindowPointer;
    private float mSymbolSum;
    private double mOffset;
    private long mSampleCount;
    private long mWordSampleCount;
    private int mMissedWordCount;
    private int mActivePhase;
    private final AtomicBoolean mFrequencyChanged = new AtomicBoolean();

    /**
     * Constructs an instance
     * @param decoder to receive the symbols of the phase that is producing words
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
        resetFraming();
        mQueue.clear();
        mOffset = 0;
        mSampleCount = 0;
        mWordSampleCount = 0;
        mMissedWordCount = 0;
        mActivePhase = 0;
    }

    /**
     * Discards the symbols and the frames that are being collected.
     */
    private void resetFraming()
    {
        for(int x = 0; x < PHASES; x++)
        {
            mMessageFramers[x] = new MotorolaTypeIIMessageFramer();
            mSymbolWindow[x] = 0;
        }

        mSymbolWindowPointer = 0;
        mSymbolSum = 0;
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
     * Processes demodulated samples at 18 kHz.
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
            float corrected = (float)(sample - mOffset);

            //Sum of the most recent symbol period of samples, which is the symbol for the phase that ends here
            mSymbolSum += corrected - mSymbolWindow[mSymbolWindowPointer];
            mSymbolWindow[mSymbolWindowPointer] = corrected;

            if(++mSymbolWindowPointer >= PHASES)
            {
                mSymbolWindowPointer = 0;

                //Sum the window again to stop rounding error building up in the running sum
                float sum = 0;

                for(float value : mSymbolWindow)
                {
                    sum += value;
                }

                mSymbolSum = sum;
            }

            //A positive frequency deviation is a one bit
            boolean bit = mSymbolSum >= 0;
            int phase = (int)(mSampleCount % PHASES);

            if(phase == mActivePhase)
            {
                mDecoder.symbol(bit, mSymbolSum / PHASES + (float)mOffset);
            }

            CorrectedBinaryMessage frame = mMessageFramers[phase].process(bit);

            if(frame != null)
            {
                //Adjacent phases decode the same word within a few samples of each other.  The first is used.
                if(mSampleCount - mWordSampleCount > WORD_SAMPLES / 2)
                {
                    OutboundSignallingWord word = new OutboundSignallingWord(frame);

                    //A word that fails the checksum is left for another phase to decode
                    if(word.isValid())
                    {
                        mWordSampleCount = mSampleCount;
                        mMissedWordCount = 0;
                        mActivePhase = phase;
                        mDecoder.wordDecoded();
                        process(word);
                    }
                }
            }
            else if(mSampleCount - mWordSampleCount > WORD_SAMPLES + WORD_SAMPLES / 2)
            {
                //No phase decoded a word in the time of this word.  Once the queue holds nothing but markers there
                //is nothing left in it to process.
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
