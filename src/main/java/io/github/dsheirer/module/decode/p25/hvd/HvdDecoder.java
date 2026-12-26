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

package io.github.dsheirer.module.decode.p25.hvd;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.dsp.symbol.DibitToByteBufferAssembler;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.p25.P25FrequencyBandPreloadDataContent;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBand;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBandReceiver;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Streaming P25 HVD block decoder.
 *
 * As a FeedbackDecoder, this decoder provides its symbols to the channel's symbol view and reports the carrier offset
 * measured at each frame sync, for automatic tuner PPM correction.
 */
public class HvdDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener
{
    private static final int BITSTREAM_BUFFER_SIZE = 300;
    private final List<Runnable> mSyncListeners = new ArrayList<>();
    private final Map<Integer,IFrequencyBand> mFrequencyBands = new ConcurrentHashMap<>();
    private DibitToByteBufferAssembler mDibitAssembler = new DibitToByteBufferAssembler(BITSTREAM_BUFFER_SIZE);
    private Listener<ByteBuffer> mBufferListener;
    private double mSampleRate;
    private boolean mChannelFiltered;
    private IRealFilter mFilterI;
    private IRealFilter mFilterQ;
    private HvdDemodulator mDemodulator;
    private HvdFramer mFramer;

    public HvdDecoder()
    {
        //The carrier offset is measured in radians per symbol
        setDecimatedSampleRate(HvdDemodulator.BAUD);
    }

    public void addSyncListener(Runnable listener)
    {
        mSyncListeners.add(listener);
    }

    /**
     * Stores the control channel's frequency bands, since this channel doesn't broadcast them.
     * @param content with known frequency bands
     */
    @Subscribe
    public void process(P25FrequencyBandPreloadDataContent content)
    {
        if(content.hasData())
        {
            content.getData().forEach(band -> mFrequencyBands.put(band.getIdentifier(), band));
        }
    }

    /** Adds the frequency band to the message's channels, and sends the message to the listener */
    private void dispatch(IMessage message)
    {
        if(message instanceof IFrequencyBandReceiver receiver)
        {
            for(IBandChannelDescriptor channel: receiver.getChannels())
            {
                for(int id: channel.getFrequencyBandIdentifiers())
                {
                    if(mFrequencyBands.containsKey(id))
                    {
                        channel.setFrequencyBand(mFrequencyBands.get(id));
                    }
                }
            }
        }

        Listener<IMessage> listener = getMessageListener();

        if(listener != null)
        {
            listener.receive(message);
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.P25_HVD;
    }

    @Override
    public String getProtocolDescription()
    {
        return "P25 HVD";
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

    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        if(!Double.isFinite(sampleRate) || sampleRate <= 2 * DecodeConfigP25HVD.FILTER.stopFrequency())
        {
            throw new IllegalArgumentException("Invalid P25 HVD channel sample rate " + sampleRate);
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
            //The tuner can apply these exact taps at the delivery rate. No decimation precedes this filter.
            if(!mChannelFiltered)
            {
                float[] taps = DecodeConfigP25HVD.FILTER.getTaps(mSampleRate);
                mFilterI = FilterFactory.getRealFilter(taps);
                mFilterQ = FilterFactory.getRealFilter(taps);
            }
            mFramer = new HvdFramer(this::dispatch, this::syncDetected, this::symbolDecided);
            mDemodulator = new HvdDemodulator(mSampleRate, mFramer::receive);
        }
    }

    private void syncDetected(long position, float phaseOffset)
    {
        mSyncListeners.forEach(Runnable::run);
        //The PLL error is the correction to apply, ie the negative of the measured carrier offset
        processPLLError(-phaseOffset);
    }

    private void symbolDecided(Dibit dibit, float phase)
    {
        mDibitAssembler.receive(dibit);
        broadcast(phase);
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
