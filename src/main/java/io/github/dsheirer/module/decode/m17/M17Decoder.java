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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.nio.ByteBuffer;

/**
 * M17 digital voice and data decoder: 4800 symbols per second 4FSK, 40 ms frames.
 */
public class M17Decoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener, Listener<ComplexSamples>
{
    //M17 transmit and receive filters are root raised cosine with 0.5 roll-off
    private static final double RECEIVE_FILTER_ALPHA = 0.5;
    private final DecodeConfigM17 mConfig;
    private final M17SymbolProcessor mSymbolProcessor;
    private final M17MessageFramer mMessageFramer;
    private final M17MessageProcessor mMessageProcessor;
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mBasebandFilterI;
    private IRealFilter mBasebandFilterQ;
    /**
     * The source has applied the baseband filter (getChannelFilter()) and there's no decimation, so the configured
     * baseband filter isn't applied.  A null filter still means the decoder isn't configured.
     */
    private boolean mBasebandFilterSkipped;
    private IRealFilter mPulseShapingFilter;
    private IDemodulator mDemodulator;

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.M17;
    }

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public M17Decoder(DecodeConfigM17 config)
    {
        mConfig = config;
        mMessageProcessor = new M17MessageProcessor();
        mMessageProcessor.setMessageListener(getMessageListener());
        mMessageFramer = new M17MessageFramer(mMessageProcessor);
        mSymbolProcessor = new M17SymbolProcessor(this, mMessageFramer);
    }

    @Override
    public String getProtocolDescription()
    {
        return "M17";
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, a low-pass between the pass and stop frequencies
     * of the channel specification, for a source that can apply it instead.  The taps are designed at the sample rate
     * as a float, as the decoder designs them.
     * @param sampleRate of the filter, at which the decoder doesn't decimate
     * @param passFrequency of the channel specification
     * @param stopFrequency of the channel specification
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double sampleRate, double passFrequency,
                                                                      double stopFrequency)
    {
        return new ChannelSpecification.ChannelFilter(sampleRate, passFrequency, stopFrequency,
            rate -> ChannelFilterDesigner.designRemezLowPass((float)rate, passFrequency, stopFrequency),
            rate -> isUndecimated(rate, DecodeConfigM17.SYMBOL_RATE));
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it, for the symbol rate.
     */
    private static boolean isUndecimated(double sampleRate, int symbolRate)
    {
        float samplesPerSymbol = (float)sampleRate / symbolRate;
        return samplesPerSymbol > 4.0f && samplesPerSymbol < 10.0;
    }

    /**
     * Sets the sample rate and configures internal decoder components.
     * @param sampleRate of the channel to decode
     */
    public void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Sets the sample rate and configures internal decoder components.
     * @param sampleRate of the channel to decode
     * @param channelFiltered true if the source has already applied this decoder's channel filter
     * (getChannelFilter()) at this sample rate, so that the baseband filter is skipped when there's no decimation.  The
     * pulse shaping filter is always applied.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mBasebandFilterSkipped = false;

        float samplesPerSymbol = (float)sampleRate / DecodeConfigM17.SYMBOL_RATE;

        if(samplesPerSymbol <= 4.0f)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " + (DecodeConfigM17.SYMBOL_RATE * 4) + " Hz");
        }

        int decimation = 1;

        //Identify decimation that gets us as close to 5.0 Samples Per Symbol as possible
        while(samplesPerSymbol >= 10.0)
        {
            decimation *= 2;
            samplesPerSymbol /= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        float decimatedSampleRate = (float)sampleRate / decimation;

        //Set the decimated sample rate to use for PLL error reporting.
        setDecimatedSampleRate(decimatedSampleRate);

        int rrcSymbolSpan = 12;
        //Receive filter: root raised cosine matched to the transmit filter, normalized to unity gain at DC.
        float[] taps = FilterFactory.getRootRaisedCosineFilter(decimatedSampleRate,
                DecodeConfigM17.SYMBOL_RATE, RECEIVE_FILTER_ALPHA, rrcSymbolSpan);
        mPulseShapingFilter = new RealFIRFilter(taps);

        ChannelSpecification channel = mConfig.getChannelSpecification();
        float[] basebandTaps = ChannelFilterDesigner.designRemezLowPass(decimatedSampleRate,
                channel.getPassFrequency(), channel.getStopFrequency());
        mBasebandFilterI = FilterFactory.getRealFilter(basebandTaps);
        mBasebandFilterQ = FilterFactory.getRealFilter(basebandTaps);

        //Skip the baseband filter when the source has applied it (getChannelFilter()) and there's no decimation
        mBasebandFilterSkipped = channelFiltered && decimation == 1;

        mDemodulator = FmDemodulatorFactory.getFmDemodulator();
        mSymbolProcessor.setSamplesPerSymbol(samplesPerSymbol);
        mMessageProcessor.setMessageListener(getMessageListener());
    }

    /**
     * Primary method for processing incoming complex sample buffers
     * @param samples containing channelized complex samples
     */
    @Override
    public void receive(ComplexSamples samples)
    {
        //Update the message framer with the timestamp from the incoming sample buffer.
        mMessageFramer.setTimestamp(samples.timestamp());

        float[] i = mDecimationFilterI.decimateReal(samples.i());
        float[] q = mDecimationFilterQ.decimateReal(samples.q());

        if(!mBasebandFilterSkipped)
        {
            i = mBasebandFilterI.filter(i);
            q = mBasebandFilterQ.filter(q);
        }

        float[] demodulated = mDemodulator.demodulate(i, q);
        demodulated = mPulseShapingFilter.filter(demodulated);

        //Process demodulated samples into symbols and apply message sync detection and framing.
        mSymbolProcessor.process(demodulated);
    }

    /**
     * Implements the IByteBufferProvider interface - delegates to the symbol processor
     */
    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mSymbolProcessor.setBufferListener(listener);
    }

    /**
     * Implements the IByteBufferProvider interface - delegates to the symbol processor
     */
    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mSymbolProcessor.setBufferListener(null);
    }

    /**
     * Implements the IByteBufferProvider interface - delegates to the symbol processor
     */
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

    /**
     * Process source events
     */
    private void process(SourceEvent sourceEvent)
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
                mSymbolProcessor.resetBalance();
                break;
            case NOTIFICATION_FREQUENCY_CORRECTION_CHANGE:
                //Tuner PPM changes are small (auto-PPM steps are <= 10 Hz) and the symbol processor balance tracks the
                //change.  Resetting drops the symbol processor synchronization, and the symbol timing tracking with it,
                //until the next sync detection, which costs messages on channels with long sync intervals (ie P25
                //voice).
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
