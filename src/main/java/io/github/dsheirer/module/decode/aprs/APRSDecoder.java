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

package io.github.dsheirer.module.decode.aprs;

import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.real.IRealBufferListener;
import java.nio.ByteBuffer;
import java.util.function.LongSupplier;

/**
 * Automatic Packet Reporting System (APRS) decoder for 8 kHz FM demodulated audio: 1200 baud AFSK with the Bell 202
 * tones, carrying AX.25 frames.
 *
 * As a FeedbackDecoder, the decoder provides its soft symbols to the channel's symbol view, scaled to place the average
 * symbol magnitude on the +/- PI/2 radian lines (+PI/2 for the mark tone).
 *
 * The decoder doesn't request frequency corrections.  Each packet on an APRS channel can come from a different station
 * with its own frequency error, so there isn't a reference to correct the tuner to, and the tone detection rejects the
 * offset that a frequency error causes in the demodulated audio.
 *
 * The demodulated bitstream contains the tones (1 = mark), prior to NRZI decoding.
 */
public class APRSDecoder extends FeedbackDecoder implements IRealBufferListener, Listener<float[]>, IByteBufferProvider
{
    private static final float PI = (float)Math.PI;
    private static final float HALF_PI = PI / 2.0f;
    private static final int BITSTREAM_BUFFER_SIZE = 512;
    private final BinaryToByteBufferAssembler mBitstreamAssembler = new BinaryToByteBufferAssembler(BITSTREAM_BUFFER_SIZE);
    private final APRSMessageFramer mMessageFramer = new APRSMessageFramer();
    private final APRSSymbolProcessor mSymbolProcessor = new APRSSymbolProcessor(this::process);

    /**
     * Constructs an instance
     */
    public APRSDecoder()
    {
        mMessageFramer.setMessageListener(getMessageListener());
    }

    /**
     * Processes a soft symbol
     * @param symbol normalized to +/- 1.0
     * @return true if the symbol completes an error free flag
     */
    private boolean process(float symbol)
    {
        broadcast(Math.clamp(symbol * HALF_PI, -PI, PI));
        mBitstreamAssembler.process(symbol > 0);
        return mMessageFramer.process(symbol);
    }

    @Override
    public void receive(float[] samples)
    {
        mSymbolProcessor.process(samples);
    }

    @Override
    public Listener<float[]> getBufferListener()
    {
        return this;
    }

    @Override
    public String getProtocolDescription()
    {
        return "APRS";
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.APRS;
    }

    @Override
    public void reset()
    {
        mSymbolProcessor.reset();
        mMessageFramer.reset();
    }

    @Override
    public void start()
    {
        super.start();
        reset();
    }

    /**
     * Sets the source of message timestamps, for example the playback position of a recording.  Defaults to the
     * current time.
     */
    public void setTimestampSupplier(LongSupplier timestampSupplier)
    {
        mMessageFramer.setTimestampSupplier(timestampSupplier);
    }

    /**
     * Broadcasts any partially filled demodulated bitstream buffer, for example at the end of a recording.
     */
    public void flushBitstream()
    {
        mBitstreamAssembler.flush();
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mBitstreamAssembler.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mBitstreamAssembler.removeBufferListener(listener);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mBitstreamAssembler.hasBufferListeners();
    }
}
