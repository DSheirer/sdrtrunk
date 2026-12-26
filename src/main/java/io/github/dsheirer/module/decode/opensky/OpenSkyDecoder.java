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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.symbol.DibitToByteBufferAssembler;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenSky (L3Harris, formerly M/A-COM) 4-level FSK slot decoder.
 *
 * As a FeedbackDecoder, this decoder provides its symbols to the channel's symbol view and reports the carrier offset
 * measured at each slot sync, for automatic tuner PPM correction.  The demodulated symbols can be recorded as a
 * bitstream.
 */
public class OpenSkyDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener
{
    private static final int BITSTREAM_BUFFER_SIZE = 300;
    private static final double SYMBOL_VIEW_SCALE = Math.PI / 4;
    private final List<Runnable> mSyncListeners = new ArrayList<>();
    private DibitToByteBufferAssembler mDibitAssembler = new DibitToByteBufferAssembler(BITSTREAM_BUFFER_SIZE);
    private Listener<ByteBuffer> mBufferListener;
    private double mSampleRate;
    private boolean mChannelFiltered;
    private IRealFilter mFilterI;
    private IRealFilter mFilterQ;
    private OpenSkyDemodulator mDemodulator;
    private OpenSkyFramer mFramer;

    /**
     * Constructs an instance
     */
    public OpenSkyDecoder()
    {
        //Carrier offset corrections are in radians per symbol
        setDecimatedSampleRate(OpenSkyDemodulator.BAUD);
    }

    /** Channel filter stop frequency in Hertz.  The sample rate must be more than twice this frequency. */
    public static double getStopFrequency()
    {
        return DecodeConfigOpenSky.FILTER.stopFrequency();
    }

    /**
     * Adds a listener for slot syncs.
     * @param listener to run at each slot sync
     */
    public void addSyncListener(Runnable listener)
    {
        mSyncListeners.add(listener);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.OPENSKY;
    }

    @Override
    public String getProtocolDescription()
    {
        return "OpenSky";
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return event -> {
            switch(event.getEvent())
            {
                case NOTIFICATION_FREQUENCY_CHANGE -> reset();
                case NOTIFICATION_SAMPLE_RATE_CHANGE ->
                    setSampleRate(event.getValue().doubleValue(), event.isChannelFiltered());
                default ->
                {
                }
            }
        };
    }

    /**
     * Sets the sample rate of the complex samples.
     * @param sampleRate in Hertz
     * @param channelFiltered true if the source has applied the channel filter
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        if(!Double.isFinite(sampleRate) || sampleRate <= 2 * DecodeConfigOpenSky.FILTER.stopFrequency())
        {
            throw new IllegalArgumentException("Invalid OpenSky channel sample rate " + sampleRate);
        }

        mSampleRate = sampleRate;
        mChannelFiltered = channelFiltered;
        reset();
    }

    @Override
    public void reset()
    {
        mFilterI = null;
        mFilterQ = null;

        if(mSampleRate > 0)
        {
            if(!mChannelFiltered)
            {
                float[] taps = DecodeConfigOpenSky.FILTER.getTaps(mSampleRate);
                mFilterI = FilterFactory.getRealFilter(taps);
                mFilterQ = FilterFactory.getRealFilter(taps);
            }

            mFramer = new OpenSkyFramer(getMessageListener(), this::syncDetected, this::symbolDecided);
            mDemodulator = new OpenSkyDemodulator(mSampleRate, mFramer::receive);
        }
    }

    private void syncDetected(double carrierOffset)
    {
        mSyncListeners.forEach(Runnable::run);
        //The PLL error is the correction to apply, ie the negative of the measured carrier offset
        processPLLError((float)(-2 * Math.PI * carrierOffset / OpenSkyDemodulator.BAUD));
    }

    private void symbolDecided(int level, double value)
    {
        mDibitAssembler.receive(OpenSkySlot.toDibit(level));
        broadcast((float)Math.clamp(value * SYMBOL_VIEW_SCALE, -Math.PI, Math.PI));
    }

    @Override
    public void stop()
    {
        super.stop();

        if(mFramer != null)
        {
            mFramer.flush();
        }

        //The flushed buffer belongs to the listener, so continue with a new one if the decoder is restarted
        mDibitAssembler.flush();
        mDibitAssembler = new DibitToByteBufferAssembler(BITSTREAM_BUFFER_SIZE);
        mDibitAssembler.setBufferListener(mBufferListener);
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mBufferListener = listener;
        mDibitAssembler.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        setBufferListener(null);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mBufferListener != null;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return samples -> {
            if(isRunning() && mDemodulator != null)
            {
                mFramer.setTimestamp(samples.timestamp());
                float[] i = samples.i();
                float[] q = samples.q();

                if(mFilterI != null)
                {
                    i = mFilterI.filter(i);
                    q = mFilterQ.filter(q);
                }

                mDemodulator.process(i, q);
            }
        };
    }
}
