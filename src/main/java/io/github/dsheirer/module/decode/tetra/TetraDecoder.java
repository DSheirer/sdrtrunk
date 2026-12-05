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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.tetra.phy.TetraMessageFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.module.decode.tetra.phy.TetraSymbolProcessor;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.nio.ByteBuffer;

/**
 * TETRA pi/4-DQPSK decoder for trunked (TMO) downlink and Direct Mode (DMO) channels.  Decimates the incoming sample
 * stream to 2-4 samples per symbol, applies the root raised cosine matched filter, and the symbol processor performs
 * soft sync detection, timing and carrier offset recovery and differential demodulation.  The message framer decodes
 * the logical channels and the message processor produces the decoded messages.
 */
public class TetraDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    private static final double MINIMUM_SAMPLE_RATE = 36000.0;
    private static final double ROLL_OFF = 0.35;
    private static final int MATCHED_FILTER_SYMBOL_SPAN = 12;
    private static final double CHANNEL_FILTER_SAMPLE_RATE = 50000.0; //Hertz

    private final TetraMessageFramer mMessageFramer = new TetraMessageFramer();
    private final TetraMessageProcessor mMessageProcessor = new TetraMessageProcessor(mMessageFramer);
    private final TetraSymbolProcessor mSymbolProcessor = new TetraSymbolProcessor(this, mMessageFramer);
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mMatchedFilterI;
    private IRealFilter mMatchedFilterQ;
    /**
     * The source has applied the matched filter (getChannelFilter()) and there's no decimation, so the configured
     * matched filter isn't applied.  A null filter still means the decoder isn't configured.
     */
    private boolean mMatchedFilterSkipped;

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public TetraDecoder(DecodeConfigTetra config)
    {
        mMessageProcessor.setMessageListener(getMessageListener());
        mMessageFramer.setListener(mMessageProcessor);
        TetraMode mode = config.getMode();
        mMessageFramer.setMode(mode);
        mSymbolProcessor.setMode(mode);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRA;
    }

    @Override
    public String getProtocolDescription()
    {
        return "TETRA " + (mMessageFramer.getMode() == TetraMode.DMO ? "DMO" : "TMO");
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, the root raised cosine matched filter, for a
     * source that can apply it instead.  The filter is linear and comes ahead of the symbol processor's carrier offset
     * recovery and differential demodulation, so a source can apply it exactly.  As a matched filter it must be applied
     * exactly: the source's response must be getTaps() at its sample rate, across the transition band too, with no
     * other filter in its place and no added stop band attenuation.  The pass and stop frequencies are the edges of the
     * roll-off, (1 - alpha) and (1 + alpha) times half the symbol rate.  At the filter's sample rate the decoder
     * doesn't decimate.  The taps are designed at the sample rate, as the decoder designs them.
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter()
    {
        return new ChannelSpecification.ChannelFilter(CHANNEL_FILTER_SAMPLE_RATE,
            (1.0 - ROLL_OFF) * TetraSymbolProcessor.SYMBOL_RATE / 2.0,
            (1.0 + ROLL_OFF) * TetraSymbolProcessor.SYMBOL_RATE / 2.0,
            sampleRate -> FilterFactory.getRootRaisedCosineFilter(sampleRate, TetraSymbolProcessor.SYMBOL_RATE,
            ROLL_OFF, MATCHED_FILTER_SYMBOL_SPAN), TetraDecoder::isUndecimated);
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it.
     */
    private static boolean isUndecimated(double sampleRate)
    {
        return sampleRate >= MINIMUM_SAMPLE_RATE && sampleRate / 2 < MINIMUM_SAMPLE_RATE;
    }

    /**
     * Sets the sample rate and configures internal components.
     * @param sampleRate of the channel to decode
     */
    public void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Sets the sample rate and configures internal components.
     * @param sampleRate of the channel to decode
     * @param channelFiltered true if the source has already applied this decoder's channel filter
     * (getChannelFilter()) at this sample rate, so that the matched filter is skipped when there's no decimation.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mMatchedFilterSkipped = false;

        if(sampleRate < MINIMUM_SAMPLE_RATE)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " +
                MINIMUM_SAMPLE_RATE);
        }

        int decimation = 1;

        while((sampleRate / (decimation * 2)) >= MINIMUM_SAMPLE_RATE)
        {
            decimation *= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        double decimatedSampleRate = sampleRate / decimation;
        setDecimatedSampleRate(decimatedSampleRate);
        float[] taps = FilterFactory.getRootRaisedCosineFilter(decimatedSampleRate, TetraSymbolProcessor.SYMBOL_RATE,
            ROLL_OFF, MATCHED_FILTER_SYMBOL_SPAN);
        mMatchedFilterI = FilterFactory.getRealFilter(taps);
        mMatchedFilterQ = FilterFactory.getRealFilter(taps);

        //Skip the matched filter when the source has applied it (getChannelFilter()) and there's no decimation
        mMatchedFilterSkipped = channelFiltered && decimation == 1;

        mSymbolProcessor.setSampleRate(decimatedSampleRate);
        mMessageFramer.reset();
    }

    @Override
    public void receive(ComplexSamples samples)
    {
        if(mMatchedFilterI == null)
        {
            return;
        }

        mSymbolProcessor.setTimestamp(samples.timestamp());
        float[] i = mDecimationFilterI.decimateReal(samples.i());
        float[] q = mDecimationFilterQ.decimateReal(samples.q());

        if(!mMatchedFilterSkipped)
        {
            i = mMatchedFilterI.filter(i);
            q = mMatchedFilterQ.filter(q);
        }

        mSymbolProcessor.process(i, q);
    }

    @Override
    public void reset()
    {
        mSymbolProcessor.reset();
        mMessageFramer.reset();
        mMessageProcessor.reset();
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mSymbolProcessor.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mSymbolProcessor.setBufferListener(null);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mSymbolProcessor.hasBufferListener();
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return this::process;
    }

    @Override
    public void stop()
    {
        super.stop();
        mSymbolProcessor.dispose();
    }

    private void process(SourceEvent sourceEvent)
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
                reset();
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
                break;
        }
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }
}
