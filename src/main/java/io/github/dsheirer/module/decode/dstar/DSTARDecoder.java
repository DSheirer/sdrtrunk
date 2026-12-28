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

package io.github.dsheirer.module.decode.dstar;

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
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
 * D-STAR digital voice (DV) decoder: 4800 bits per second GMSK.
 *
 * Decimates, filters and FM demodulates the channel.  The demodulated samples are averaged over a symbol period and the
 * symbol processor recovers the bits.  The baseband filter is skipped when the source has already applied it.
 *
 * As a FeedbackDecoder, this decoder reports the measured carrier offset at each valid sync, for automatic tuner PPM
 * correction, and sends the symbols to the symbol view.  As an IByteBufferProvider it provides the bits for demodulated
 * bit stream recording, where a positive frequency deviation is a one.
 */
public class DSTARDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    private static final int BYTE_BUFFER_SIZE = 512;
    private static final double MINIMUM_SAMPLES_PER_SYMBOL = 4.0;
    private static final double MAXIMUM_SAMPLES_PER_SYMBOL = 10.0;

    /**
     * The symbol view range is +/- PI radians.  The two GMSK frequencies are shown at +/- PI/2.
     */
    private static final float SYMBOL_VIEW_LEVEL = (float)(Math.PI / 2.0);
    private static final float SYMBOL_VIEW_MAXIMUM = (float)Math.PI;

    private final DecodeConfigDSTAR mConfig;
    private final IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private final BinaryToByteBufferAssembler mByteBufferAssembler = new BinaryToByteBufferAssembler(BYTE_BUFFER_SIZE);
    private final DSTARMessageProcessor mMessageProcessor = new DSTARMessageProcessor();
    private final DSTARMessageFramer mMessageFramer = new DSTARMessageFramer(mMessageProcessor);
    private final DSTARSymbolProcessor mSymbolProcessor = new DSTARSymbolProcessor(this, mMessageFramer);
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mBasebandFilterI;
    private IRealFilter mBasebandFilterQ;
    /**
     * The source has applied the baseband filter (getChannelFilter()) and there's no decimation, so the configured
     * baseband filter isn't applied.
     */
    private boolean mBasebandFilterSkipped;
    private IRealFilter mSymbolFilter;

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public DSTARDecoder(DecodeConfigDSTAR config)
    {
        mConfig = config;
        mMessageProcessor.setMessageListener(getMessageListener());
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DSTAR;
    }

    @Override
    public String getProtocolDescription()
    {
        return "D-STAR";
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, a low-pass between the pass and stop frequencies
     * of the channel specification, for a source that can apply it instead.
     * @param sampleRate of the filter, at which the decoder doesn't decimate
     * @param passFrequency of the channel specification
     * @param stopFrequency of the channel specification
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double sampleRate, double passFrequency,
                                                                      double stopFrequency)
    {
        return new ChannelSpecification.ChannelFilter(sampleRate, passFrequency, stopFrequency,
            rate -> ChannelFilterDesigner.designRemezLowPass(rate, passFrequency, stopFrequency),
            DSTARDecoder::isUndecimated);
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it.
     */
    private static boolean isUndecimated(double sampleRate)
    {
        double samplesPerSymbol = sampleRate / DecodeConfigDSTAR.SYMBOL_RATE;
        return samplesPerSymbol > MINIMUM_SAMPLES_PER_SYMBOL && samplesPerSymbol < MAXIMUM_SAMPLES_PER_SYMBOL;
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
     * symbol filter after the FM demodulator is always applied.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mBasebandFilterSkipped = false;

        if(sampleRate / DecodeConfigDSTAR.SYMBOL_RATE <= MINIMUM_SAMPLES_PER_SYMBOL)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be more than " +
                (DecodeConfigDSTAR.SYMBOL_RATE * MINIMUM_SAMPLES_PER_SYMBOL) + " Hz");
        }

        int decimation = 1;

        //Decimate to between 5 and 10 samples per symbol
        while(sampleRate / decimation / DecodeConfigDSTAR.SYMBOL_RATE >= MAXIMUM_SAMPLES_PER_SYMBOL)
        {
            decimation *= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        double decimatedSampleRate = sampleRate / decimation;

        //Set the decimated sample rate to use for PLL error reporting.
        setDecimatedSampleRate(decimatedSampleRate);

        ChannelSpecification channel = mConfig.getChannelSpecification();
        float[] taps = ChannelFilterDesigner.designRemezLowPass(decimatedSampleRate, channel.getPassFrequency(),
            channel.getStopFrequency());
        mBasebandFilterI = FilterFactory.getRealFilter(taps);
        mBasebandFilterQ = FilterFactory.getRealFilter(taps);

        //Skip the baseband filter when the source has applied it (getChannelFilter()) and there's no decimation
        mBasebandFilterSkipped = channelFiltered && decimation == 1;

        mSymbolFilter = new RealFIRFilter(FilterFactory.getIntegrateAndDump(decimatedSampleRate,
            DecodeConfigDSTAR.SYMBOL_RATE));
        mSymbolProcessor.setSampleRate(decimatedSampleRate);
        mMessageProcessor.setMessageListener(getMessageListener());
    }

    /**
     * Primary method for processing incoming complex sample buffers
     * @param samples containing channelized complex samples
     */
    @Override
    public void receive(ComplexSamples samples)
    {
        if(mDecimationFilterI == null)
        {
            return;
        }

        //Update the message framer with the timestamp from the incoming sample buffer.
        mMessageFramer.setTimestamp(samples.timestamp());

        float[] i = mDecimationFilterI.decimateReal(samples.i());
        float[] q = mDecimationFilterQ.decimateReal(samples.q());

        if(!mBasebandFilterSkipped)
        {
            i = mBasebandFilterI.filter(i);
            q = mBasebandFilterQ.filter(q);
        }

        mSymbolProcessor.process(mSymbolFilter.filter(mDemodulator.demodulate(i, q)));
    }

    /**
     * Receives each demodulated symbol from the symbol processor, for the bit stream and the symbol view.
     * @param symbol soft value, nominally +1 for a positive and -1 for a negative frequency deviation
     */
    void symbol(float symbol)
    {
        mByteBufferAssembler.process(symbol >= 0);
        broadcast(Math.clamp(symbol * SYMBOL_VIEW_LEVEL, -SYMBOL_VIEW_MAXIMUM, SYMBOL_VIEW_MAXIMUM));
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mByteBufferAssembler.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mByteBufferAssembler.removeBufferListener(listener);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mByteBufferAssembler.hasBufferListeners();
    }

    @Override
    public void stop()
    {
        super.stop();

        //Provide the bits of the final, partially filled buffer, for example at the end of a recording
        mByteBufferAssembler.flush();
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return this::process;
    }

    /**
     * Process source events
     */
    private void process(SourceEvent sourceEvent)
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
                mSymbolProcessor.resetLevels();
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
                break;
            default:
                break;
        }
    }
}
