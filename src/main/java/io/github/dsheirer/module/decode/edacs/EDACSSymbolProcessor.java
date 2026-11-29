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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.sample.Listener;

/**
 * EDACS control channel symbol processor.  Slices demodulated samples at 48 kHz, or 5 samples per symbol, into symbols
 * and sends them to the message framers.
 *
 * The symbol timing is not recovered.  A message framer runs on each of the 5 sample phases and each message is sent
 * once, from whichever phase decodes it first.  A framer only produces a message that passes error detection, so a
 * phase that produces a message is a usable phase.
 *
 * The carrier offset tracker follows the mean of the demodulated samples.  It is slow against the symbol rate so that
 * it does not follow the data.
 */
public class EDACSSymbolProcessor
{
    private static final int PHASES = AbstractEDACSDecoder.SAMPLES_PER_SYMBOL;

    /**
     * Samples after a message during which only the phase that sent it may send again.  Longer than the 5 samples
     * within which the other phases decode the same message and far shorter than the 1440 samples between messages,
     * so the phase is in effect chosen again for every message.
     */
    private static final long PHASE_HOLD_SAMPLES = 100;
    private static final double OFFSET_TRACKER_GAIN = 0.001;
    private static final double OFFSET_MAXIMUM = 2.0;

    private final AbstractEDACSDecoder mDecoder;
    private final Listener<IMessage> mMessageListener;
    private final EDACSMessageFramer[] mMessageFramers = new EDACSMessageFramer[PHASES];
    private final boolean mEsk;
    private long mSampleCount;
    private long mMessageSampleCount;
    private int mActivePhase;
    private double mOffset;

    /**
     * Constructs an instance
     * @param decoder to receive the symbols of the phase that is producing messages
     * @param messageListener to receive the messages
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSSymbolProcessor(AbstractEDACSDecoder decoder, Listener<IMessage> messageListener, boolean esk)
    {
        mDecoder = decoder;
        mMessageListener = messageListener;
        mEsk = esk;
        reset();
    }

    /**
     * Resets this processor, for example when the sample rate of the source changes.
     */
    public void reset()
    {
        for(int x = 0; x < PHASES; x++)
        {
            mMessageFramers[x] = new EDACSMessageFramer(mEsk);
        }

        mSampleCount = 0;
        mMessageSampleCount = -PHASE_HOLD_SAMPLES - 1;
        mActivePhase = 0;
        mOffset = 0.0;
    }

    /**
     * Processes demodulated samples at 48 kHz.
     * @param samples to process
     */
    public void process(float[] samples)
    {
        for(float sample : samples)
        {
            mOffset = Math.clamp(mOffset * (1.0 - OFFSET_TRACKER_GAIN) + sample * OFFSET_TRACKER_GAIN,
                -OFFSET_MAXIMUM, OFFSET_MAXIMUM);

            //A negative frequency deviation is a one bit.  The framer corrects the polarity from the sync pattern.
            boolean positive = (sample - (float)mOffset) >= 0;
            boolean bit = !positive;
            int phase = (int)(mSampleCount % PHASES);

            if(phase == mActivePhase)
            {
                mDecoder.symbol(bit, positive, sample);
            }

            EDACSExtendedAddressingMessage message = mMessageFramers[phase].process(bit);

            //The phases that decode the same message finish within 5 samples of each other, so a message from another
            //phase that soon after is the same message again.
            if(message != null && (phase == mActivePhase || mSampleCount - mMessageSampleCount > PHASE_HOLD_SAMPLES))
            {
                mActivePhase = phase;
                mMessageSampleCount = mSampleCount;
                mDecoder.messageDecoded();
                mMessageListener.receive(message);
            }

            mSampleCount++;
        }
    }
}
