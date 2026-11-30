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

    private final TetraMessageFramer mMessageFramer = new TetraMessageFramer();
    private final TetraMessageProcessor mMessageProcessor = new TetraMessageProcessor(mMessageFramer);
    private final TetraSymbolProcessor mSymbolProcessor = new TetraSymbolProcessor(this, mMessageFramer);
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mMatchedFilterI;
    private IRealFilter mMatchedFilterQ;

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
     * Sets the sample rate and configures internal components.
     * @param sampleRate of the channel to decode
     */
    public void setSampleRate(double sampleRate)
    {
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
        mSymbolProcessor.process(mMatchedFilterI.filter(i), mMatchedFilterQ.filter(q));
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
                setSampleRate(sourceEvent.getValue().doubleValue());
                break;
        }
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }
}
