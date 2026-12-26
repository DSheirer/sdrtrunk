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
import io.github.dsheirer.module.decode.tetrapol.phy.FrameSynchronizer;
import io.github.dsheirer.sample.Listener;
import java.nio.ByteBuffer;

/**
 * Frames a demodulated TETRAPOL bitstream (.bits recording) into messages.  The recorded bits are polarity corrected
 * hard decisions, most significant bit first in each byte, which are converted to soft symbols and processed by the
 * same frame synchronizer and message framer that the decoder uses.
 */
public class TetrapolBitStreamFramer
{
    private static final double MILLISECONDS_PER_BIT = 1000.0 / DecodeConfigTetrapol.SYMBOL_RATE;
    private final MessageFramer mMessageFramer;
    private final FrameSynchronizer mFrameSynchronizer;
    private long mStartTimestamp;
    private long mBitCount;

    /**
     * Constructs an instance
     * @param config for the decoder (band and scrambling code)
     */
    public TetrapolBitStreamFramer(DecodeConfigTetrapol config)
    {
        mMessageFramer = new MessageFramer(config);
        mFrameSynchronizer = new FrameSynchronizer(mMessageFramer);
    }

    /**
     * Registers the message listener
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageFramer.setMessageListener(listener);
    }

    /**
     * Message framer
     */
    public MessageFramer getMessageFramer()
    {
        return mMessageFramer;
    }

    /**
     * Sets the timestamp of the start of the recording.
     */
    public void setStartTimestamp(long timestamp)
    {
        mStartTimestamp = timestamp;
        mBitCount = 0;
        mFrameSynchronizer.setTimestamp(timestamp);
    }

    /**
     * Sets the recording center frequency, used to detect the frequency band (VHF or UHF) when it is automatic.
     */
    public void setFrequency(long frequency)
    {
        if(frequency > 0)
        {
            mMessageFramer.setFrequency(frequency);
        }
    }

    /**
     * Processes a single bit
     */
    public void process(boolean bit)
    {
        mFrameSynchronizer.process(bit ? 1.0f : -1.0f);
        mBitCount++;

        if((mBitCount & 0xFF) == 0)
        {
            mFrameSynchronizer.setTimestamp(mStartTimestamp + (long)(mBitCount * MILLISECONDS_PER_BIT));
        }
    }

    /**
     * Processes a buffer of packed bits, most significant bit first.
     */
    public void process(ByteBuffer buffer)
    {
        for(byte value : buffer.array())
        {
            for(int x = 7; x >= 0; x--)
            {
                process(((value >> x) & 1) == 1);
            }
        }
    }
}
