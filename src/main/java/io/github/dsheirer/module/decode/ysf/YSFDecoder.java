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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Iterator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Yaesu System Fusion (YSF) decoder: 4800 symbols per second C4FM, 100 ms frames.
 */
public class YSFDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener, Listener<ComplexSamples>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(YSFDecoder.class);
    //YSF transmit and receive filters are root raised cosine with 0.2 roll-off
    private static final double RECEIVE_FILTER_ALPHA = 0.2;
    private final DecodeConfigYSF mConfig;
    private final YSFSymbolProcessor mSymbolProcessor;
    private final YSFMessageFramer mMessageFramer;
    private final YSFMessageProcessor mMessageProcessor;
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
        return DecoderType.YSF;
    }

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public YSFDecoder(DecodeConfigYSF config)
    {
        mConfig = config;
        mMessageProcessor = new YSFMessageProcessor();
        mMessageProcessor.setMessageListener(getMessageListener());
        mMessageFramer = new YSFMessageFramer(mMessageProcessor);
        mSymbolProcessor = new YSFSymbolProcessor(this, mMessageFramer);
    }

    @Override
    public String getProtocolDescription()
    {
        return "YSF";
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
            rate -> isUndecimated(rate, DecodeConfigYSF.SYMBOL_RATE));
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

        float samplesPerSymbol = (float)sampleRate / DecodeConfigYSF.SYMBOL_RATE;

        if(samplesPerSymbol <= 4.0f)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " + (DecodeConfigYSF.SYMBOL_RATE * 4) + " Hz");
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
        int inverseSyncSymbolSpan = 4;
        //Create an RRC pulse shaping filter convolved with an inverse sync (ie restoration) filter.
        float[] taps = FilterFactory.getRootRaisedCosineInverseSincFilter(decimatedSampleRate,
                DecodeConfigYSF.SYMBOL_RATE, RECEIVE_FILTER_ALPHA, rrcSymbolSpan,
                inverseSyncSymbolSpan);
        mPulseShapingFilter = new RealFIRFilter(taps);
        setSymbolMagnitudeDelay(taps.length);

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

        //Signal magnitude for the modulation analysis display, only while it's showing
        float[] magnitudes = getSymbolMagnitudes(i, q);

        float[] demodulated = mDemodulator.demodulate(i, q);
        demodulated = mPulseShapingFilter.filter(demodulated);

        //Process demodulated samples into symbols and apply message sync detection and framing.
        mSymbolProcessor.process(demodulated, null, null, magnitudes);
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

    /**
     * Debug listener for offline decoding of a recording.
     */
    public static class DebugListener implements Listener<IMessage>
    {
        private int mInvalidMessages;
        private int mValidMessages;
        private int mValidMessageBitErrors;

        public void log()
        {
            System.out.println("Invalid: " + mInvalidMessages + " Valid: " + mValidMessages + " Valid-Bit Errors: " +
                mValidMessageBitErrors);
        }

        @Override
        public void receive(IMessage message)
        {
            if(message instanceof YSFMessage ysf)
            {
                if(ysf.isValid())
                {
                    mValidMessages++;
                    mValidMessageBitErrors += ysf.getMessage().getCorrectedBitCount();
                    System.out.println("BE:" + ysf.getMessage().getCorrectedBitCount() + " " + ysf);
                }
                else
                {
                    mInvalidMessages++;
                    System.out.println("\t\tBE:" + ysf.getMessage().getCorrectedBitCount() + " " + ysf);
                }
            }
            else
            {
                System.out.println(message.toString());
            }
        }
    }

    /**
     * Decodes a baseband recording.
     * @param args optional path to the recording
     */
    public static void main(String[] args)
    {
        String file = args.length > 0 ? args[0] : "/run/media/denny/T9/Recordings/YSF/" +
            "20230612_001005_147315000_HAM_KD0WY_2m_Repeater_Clinton__IA_54_baseband.wav";
        System.out.println("Processing File: " + file);
        YSFDecoder decoder = new YSFDecoder(new DecodeConfigYSF());
        decoder.start();
        DebugListener listener = new DebugListener();
        decoder.setMessageListener(listener);

        try(ComplexWaveSource source = new ComplexWaveSource(new File(file), false))
        {
            source.setListener(iNativeBuffer -> {
                Iterator<ComplexSamples> it = iNativeBuffer.iterator();

                while(it.hasNext())
                {
                    decoder.receive(it.next());
                }
            });
            source.start();
            decoder.setSampleRate(source.getSampleRate());

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(IOException ioe)
        {
            LOGGER.info("End of recording");
        }

        listener.log();
    }
}
