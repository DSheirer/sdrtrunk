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

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.tetrapol.phy.IFrameListener;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameSynchronizer;
import io.github.dsheirer.module.decode.tetrapol.phy.SymbolProcessor;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.nio.ByteBuffer;

/**
 * TETRAPOL decoder (PAS 0001-2 radio air interface): GMSK BT 0.25 at 8000 bits per second with 160-bit frames.
 *
 * Processing: decimation, baseband channel filter, FM demodulator, symbol filter, GMSK symbol processor (timing and
 * balance) with PLL error feedback, frame synchronizer (soft sync detection with automatic polarity), then the message
 * framer (descrambling, channel decoding, logical channel assembly and message creation).
 */
public class TetrapolDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    public static final double MINIMUM_SAMPLES_PER_SYMBOL = 4.0;
    public static final double MAXIMUM_SAMPLES_PER_SYMBOL = 10.0;
    /**
     * Preferred sample rate for a channel that the source has filtered with getChannelFilter() (6.25 samples per symbol).
     */
    private static final double CHANNEL_FILTER_SAMPLE_RATE = 50000.0;
    /**
     * Post-demodulation symbol filter: passes the GMSK frequency pulse while removing out of band noise.
     */
    private static final double SYMBOL_FILTER_PASS_FREQUENCY = 3000.0;
    private static final double SYMBOL_FILTER_STOP_FREQUENCY = 6000.0;
    private final DecodeConfigTetrapol mConfig;
    private final MessageFramer mMessageFramer;
    private final FrameSynchronizer mFrameSynchronizer;
    private final SymbolProcessor mSymbolProcessor;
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
    private IDemodulator mDemodulator;

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public TetrapolDecoder(DecodeConfigTetrapol config)
    {
        mConfig = config;
        mMessageFramer = new MessageFramer(config);
        mFrameSynchronizer = new FrameSynchronizer(mMessageFramer);
        mFrameSynchronizer.setPolarity(config.getPolarity());
        mMessageFramer.setRealignmentRequestListener(mFrameSynchronizer::requestRealignment);
        mSymbolProcessor = new SymbolProcessor(this, mFrameSynchronizer);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRAPOL;
    }

    @Override
    public String getProtocolDescription()
    {
        return "TETRAPOL";
    }

    /**
     * Message framer
     */
    public MessageFramer getMessageFramer()
    {
        return mMessageFramer;
    }

    /**
     * Symbol processor (for testing)
     */
    public SymbolProcessor getSymbolProcessor()
    {
        return mSymbolProcessor;
    }

    /**
     * Frame synchronizer (for testing)
     */
    public FrameSynchronizer getFrameSynchronizer()
    {
        return mFrameSynchronizer;
    }

    /**
     * Overrides the frame listener (for testing)
     */
    public void setFrameListener(IFrameListener listener)
    {
        mFrameSynchronizer.setFrameListener(listener);
    }

    @Override
    public void start()
    {
        super.start();
        mMessageFramer.setMessageListener(getMessageListener());
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, for a source that can apply it instead (ie the
     * overlap-save channelizer).  At the filter's sample rate the decoder doesn't decimate.  The taps are designed at
     * the sample rate as a float, as the decoder designs them.
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter()
    {
        return new ChannelSpecification.ChannelFilter(CHANNEL_FILTER_SAMPLE_RATE,
            DecodeConfigTetrapol.CHANNEL_PASS_FREQUENCY, DecodeConfigTetrapol.CHANNEL_STOP_FREQUENCY,
            sampleRate -> ChannelFilterDesigner.designRemezLowPass((float)sampleRate,
                DecodeConfigTetrapol.CHANNEL_PASS_FREQUENCY, DecodeConfigTetrapol.CHANNEL_STOP_FREQUENCY),
            TetrapolDecoder::isUndecimated);
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it.
     */
    private static boolean isUndecimated(double sampleRate)
    {
        double samplesPerSymbol = sampleRate / DecodeConfigTetrapol.SYMBOL_RATE;
        return samplesPerSymbol >= MINIMUM_SAMPLES_PER_SYMBOL && samplesPerSymbol < MAXIMUM_SAMPLES_PER_SYMBOL;
    }

    /**
     * Sets the sample rate and configures the decimation and filters.
     * @param sampleRate of the incoming complex samples
     */
    public void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Sets the sample rate and configures the decimation and filters.
     * @param sampleRate of the incoming complex samples
     * @param channelFiltered true if the source has already applied this decoder's channel filter
     * (getChannelFilter()) at this sample rate, so that the baseband filter is skipped when there's no decimation.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mBasebandFilterSkipped = false;
        double samplesPerSymbol = sampleRate / DecodeConfigTetrapol.SYMBOL_RATE;

        if(samplesPerSymbol < MINIMUM_SAMPLES_PER_SYMBOL)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " +
                (DecodeConfigTetrapol.SYMBOL_RATE * MINIMUM_SAMPLES_PER_SYMBOL) + " Hz");
        }

        int decimation = 1;

        while(samplesPerSymbol >= MAXIMUM_SAMPLES_PER_SYMBOL)
        {
            decimation *= 2;
            samplesPerSymbol /= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        float decimatedSampleRate = (float)(sampleRate / decimation);
        setDecimatedSampleRate(decimatedSampleRate);

        float[] basebandTaps = ChannelFilterDesigner.designRemezLowPass(decimatedSampleRate,
            DecodeConfigTetrapol.CHANNEL_PASS_FREQUENCY, DecodeConfigTetrapol.CHANNEL_STOP_FREQUENCY);
        mBasebandFilterI = FilterFactory.getRealFilter(basebandTaps);
        mBasebandFilterQ = FilterFactory.getRealFilter(basebandTaps);

        //Skip the baseband filter when the source has applied it (getChannelFilter()) and there's no decimation
        mBasebandFilterSkipped = channelFiltered && decimation == 1;

        float[] symbolTaps = ChannelFilterDesigner.designRemezLowPass(decimatedSampleRate,
            SYMBOL_FILTER_PASS_FREQUENCY, SYMBOL_FILTER_STOP_FREQUENCY);
        mSymbolFilter = FilterFactory.getRealFilter(symbolTaps);

        mDemodulator = FmDemodulatorFactory.getFmDemodulator();
        mSymbolProcessor.setSamplesPerSymbol((float)samplesPerSymbol);
        mMessageFramer.setMessageListener(getMessageListener());
    }

    @Override
    public void receive(ComplexSamples samples)
    {
        if(mDemodulator == null)
        {
            return;
        }

        mFrameSynchronizer.setTimestamp(samples.timestamp());
        float[] i = mDecimationFilterI.decimateReal(samples.i());
        float[] q = mDecimationFilterQ.decimateReal(samples.q());

        if(!mBasebandFilterSkipped)
        {
            i = mBasebandFilterI.filter(i);
            q = mBasebandFilterQ.filter(q);
        }

        float[] demodulated = mSymbolFilter.filter(mDemodulator.demodulate(i, q));
        mSymbolProcessor.process(demodulated);
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    @Override
    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mFrameSynchronizer.setBufferListener(listener);
    }

    @Override
    public void removeBufferListener(Listener<ByteBuffer> listener)
    {
        mFrameSynchronizer.setBufferListener(null);
    }

    @Override
    public boolean hasBufferListeners()
    {
        return mFrameSynchronizer.hasBufferListener();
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
        mFrameSynchronizer.dispose();
    }

    private void process(SourceEvent sourceEvent)
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
                mSymbolProcessor.resetBalance();
                mFrameSynchronizer.reset();
                mMessageFramer.setFrequency(sourceEvent.getValue().longValue());
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
                break;
        }
    }
}
