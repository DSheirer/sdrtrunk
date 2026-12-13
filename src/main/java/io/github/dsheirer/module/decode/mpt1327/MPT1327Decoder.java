/*
 * *****************************************************************************
 * Copyright (C) 2014-2022 Dennis Sheirer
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
package io.github.dsheirer.module.decode.mpt1327;

import io.github.dsheirer.bits.IBinarySymbolProcessor;
import io.github.dsheirer.dsp.afsk.AFSK1200Decoder;
import io.github.dsheirer.dsp.afsk.AFSK1200SoftDecoder;
import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.real.IRealBufferListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.function.LongSupplier;

/**
 * MPT-1327 decoder for 8 kHz FM demodulated audio.
 *
 * The default soft decision AFSK decoder detects the bits coherently (as MSK, with carrier phase tracking), re-anchors
 * symbol timing at each sync and provides bit reliabilities for the message framer's codeword repair.  The legacy hard decision AFSK decoder remains available for comparison.
 *
 * As a FeedbackDecoder, the decoder provides its symbols to the channel's symbol view: each bit's soft value with a gain
 * that places the average symbol magnitude on the +/- PI/2 radian lines (+PI/2 for a 1 bit).  Symbols fall above and
 * below the lines by their spread, so a clean signal shows one tight band centered on each of +/- PI/2 and noise spreads
 * them.  Symbols are limited only to the view's +/- PI range.  The legacy hard decision decoder provides +/- PI/2.
 *
 * Frequency correction: the soft decision decoder measures the carrier offset (the DC offset of the FM demodulated
 * audio) over each 128-bit control channel slot, at each strong sync that follows the previous one by one slot, and
 * requests a correction for it.  The audio is in radians per sample at the FM demodulator's sample rate, which the
 * decoder determines from the channel sample rate and the FM channel bandwidth, as the FM demodulator does.
 */
public class MPT1327Decoder extends FeedbackDecoder implements IRealBufferListener, Listener<float[]>,
    IBinarySymbolProcessor, IByteBufferProvider, ISourceEventListener
{
    private final static Logger mLog = LoggerFactory.getLogger(MPT1327Decoder.class);

    /* Message length -- longest possible message is:
     *   4xREVS + 16xSYNC + 64xADD1 + 64xDCW1 + 64xDCW2 + 64xDCW3 + 64xDCW4 */
    public static final int MESSAGE_LENGTH = 350;

    private MPT1327MessageFramer mMessageFramer;
    private MPT1327MessageProcessor mMessageProcessor;
    private BinaryToByteBufferAssembler mBinaryToByteBufferAssembler = new BinaryToByteBufferAssembler(512);
    private static final float PI = (float)Math.PI;
    private static final float HALF_PI = PI / 2.0f;
    /* Averaging gain of the symbol magnitude that sets the symbol view gain */
    private static final float SYMBOL_LEVEL_GAIN = 0.01f;
    private float mSymbolLevel = 1.0f;
    private static final int SLOT_LENGTH = 128;
    private final double mChannelBandwidth;
    private boolean mDemodulatedSampleRateKnown;
    private final AFSK1200Decoder mLegacyDecoder;
    private AFSK1200SoftDecoder mSoftDecoder;

    /**
     * Constructs an instance that uses the soft decision AFSK decoder.
     * @param sync pattern variant of the system
     */
    public MPT1327Decoder(Sync sync)
    {
        this(sync, true);
    }

    /**
     * Constructs an instance that uses the soft decision AFSK decoder.
     * @param sync pattern variant of the system
     * @param channelBandwidth of the FM demodulator, to convert carrier offset measurements to Hertz
     */
    public MPT1327Decoder(Sync sync, double channelBandwidth)
    {
        this(sync, true, channelBandwidth);
    }

    /**
     * Constructs an instance with the default FM channel bandwidth.
     * @param sync pattern variant of the system
     * @param softDecision true for the soft decision AFSK decoder, false for the legacy hard decision AFSK decoder
     */
    public MPT1327Decoder(Sync sync, boolean softDecision)
    {
        this(sync, softDecision, FMDemodulatorModule.DEFAULT_CHANNEL_BANDWIDTH);
    }

    /**
     * Constructs an instance
     * @param sync pattern variant of the system
     * @param softDecision true for the soft decision AFSK decoder, false for the legacy hard decision AFSK decoder
     */
    public MPT1327Decoder(Sync sync, boolean softDecision, double channelBandwidth)
    {
        mChannelBandwidth = channelBandwidth;

        if(softDecision)
        {
            mSoftDecoder = new AFSK1200SoftDecoder(sync != Sync.NORMAL);
            mSoftDecoder.addSyncPattern(sync.getControlSyncPattern().getPattern());
            mSoftDecoder.addSyncPattern(sync.getTrafficSyncPattern().getPattern());
            mSoftDecoder.setListener(this::process);
            mSoftDecoder.setCarrierOffsetListener(this::carrierOffset, SLOT_LENGTH);
            mLegacyDecoder = null;
        }
        else
        {
            mLegacyDecoder = new AFSK1200Decoder(sync == Sync.NORMAL ? AFSK1200Decoder.Output.NORMAL :
                AFSK1200Decoder.Output.INVERTED);
            mLegacyDecoder.setSymbolProcessor(this);
        }

        //Fully decoded and framed messages processor
        mMessageProcessor = new MPT1327MessageProcessor();
        mMessageProcessor.setMessageListener(getMessageListener());

        //Control and traffic channel message framer
        mMessageFramer = new MPT1327MessageFramer(sync);
        mMessageFramer.setMessageListener(mMessageProcessor);
        mMessageFramer.setSyncLossListener(mMessageProcessor::syncLoss);
    }

    /**
     * Indicates if this decoder uses the soft decision AFSK decoder.
     */
    public boolean isSoftDecision()
    {
        return mSoftDecoder != null;
    }

    @Override
    public void receive(float[] realBuffer)
    {
        if(mSoftDecoder != null)
        {
            mSoftDecoder.receive(realBuffer);
        }
        else
        {
            mLegacyDecoder.receive(realBuffer);
        }
    }

    /**
     * Processes a hard decision bit from the legacy AFSK decoder, or a demodulated bitstream.
     */
    public void process(boolean symbol)
    {
        broadcast(symbol ? HALF_PI : -HALF_PI);
        mMessageFramer.process(symbol);
        mBinaryToByteBufferAssembler.process(symbol);
    }

    /**
     * Processes a bit and its soft value from the soft decision AFSK decoder.
     */
    private void process(boolean symbol, float soft)
    {
        //Gain that places the average symbol magnitude on the +/- PI/2 lines
        mSymbolLevel += SYMBOL_LEVEL_GAIN * (Math.abs(soft) - mSymbolLevel);
        broadcast(Math.clamp(soft / Math.max(mSymbolLevel, 0.01f) * HALF_PI, -PI, PI));
        mMessageFramer.process(symbol, soft);
        mBinaryToByteBufferAssembler.process(symbol);
    }

    /**
     * Number of codewords repaired with soft decisions, for diagnostics.
     */
    public int getRepairedCodewords()
    {
        return mMessageFramer.getRepairedCodewords();
    }

    @Override
    public Listener<float[]> getBufferListener()
    {
        return this;
    }

    /**
     * Requests a frequency correction for a carrier offset measured at a sync.  The correction has the opposite sign
     * to the offset.
     * @param audioMean carrier offset in radians per sample at the FM demodulator's sample rate
     */
    private void carrierOffset(float audioMean)
    {
        if(mDemodulatedSampleRateKnown)
        {
            processPLLError(-audioMean);
        }
    }

    /**
     * Source events: the channel sample rate, to determine the FM demodulator's sample rate.
     */
    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return sourceEvent -> {
            if(sourceEvent.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                setDecimatedSampleRate(FMDemodulatorModule.getDemodulatedSampleRate(
                    sourceEvent.getValue().doubleValue(), mChannelBandwidth));
                mDemodulatedSampleRateKnown = true;
            }
        };
    }

    @Override
    public String getProtocolDescription()
    {
        return "MPT-1327";
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.MPT1327;
    }

    @Override
    public void reset()
    {
    }

    @Override
    public void start()
    {
        super.start();
        mMessageFramer.reset();
        mSymbolLevel = 1.0f;

        if(mSoftDecoder != null)
        {
            mSoftDecoder.reset();
        }
    }

    /**
     * Broadcasts any partially filled demodulated bitstream buffer, for example at the end of a recording.
     */
    public void flushBitstream()
    {
        mBinaryToByteBufferAssembler.flush();
    }

    /**
     * Sets the source of message timestamps, for example the playback position of a recording.  Defaults to the
     * current time.
     * @param timestampSupplier for message timestamps
     */
    public void setTimestampSupplier(LongSupplier timestampSupplier)
    {
        mMessageProcessor.setTimestampSupplier(timestampSupplier);
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mBinaryToByteBufferAssembler.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mBinaryToByteBufferAssembler.removeBufferListener(listener);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mBinaryToByteBufferAssembler.hasBufferListeners();
    }
}
