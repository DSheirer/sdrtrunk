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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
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
 * dPMR (digital Private Mobile Radio, ETSI TS 102 658) decoder: 2400 symbols per second 4FSK in 6.25 kHz channels,
 * with root raised cosine (alpha 0.2) pulse shaping.
 */
public class DPMRDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DPMRDecoder.class);
    private static final double RECEIVE_FILTER_ALPHA = 0.2;
    private final DecodeConfigDPMR mConfig;
    private final DPMRSymbolProcessor mSymbolProcessor;
    private final DPMRMessageFramer mMessageFramer;
    private final DPMRMessageProcessor mMessageProcessor;
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mBasebandFilterI;
    private IRealFilter mBasebandFilterQ;
    private boolean mBasebandFilterSkipped;
    private IRealFilter mPulseShapingFilter;
    private IDemodulator mDemodulator;
    private boolean mInverted;

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public DPMRDecoder(DecodeConfigDPMR config)
    {
        mConfig = config;
        mMessageProcessor = new DPMRMessageProcessor();
        mMessageProcessor.setMessageListener(getMessageListener());
        mMessageFramer = new DPMRMessageFramer(mMessageProcessor);
        mSymbolProcessor = new DPMRSymbolProcessor(this, mMessageFramer);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DPMR;
    }

    @Override
    public String getProtocolDescription()
    {
        return "dPMR";
    }

    /**
     * Inverts the demodulated signal, for recordings with a spectral inversion (ie I/Q swapped).  Test use only.
     */
    void setInverted(boolean inverted)
    {
        mInverted = inverted;
    }

    /**
     * Creates the channel filter for the channel specification.
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double sampleRate, double passFrequency,
                                                                      double stopFrequency)
    {
        return new ChannelSpecification.ChannelFilter(sampleRate, passFrequency, stopFrequency,
            rate -> ChannelFilterDesigner.designRemezLowPass((float)rate, passFrequency, stopFrequency),
            DPMRDecoder::isUndecimated);
    }

    /**
     * Indicates if the sample rate requires no decimation (4 - 10 samples per symbol)
     */
    private static boolean isUndecimated(double sampleRate)
    {
        double samplesPerSymbol = sampleRate / DecodeConfigDPMR.SYMBOL_RATE;
        return samplesPerSymbol > 4.0 && samplesPerSymbol < 10.0;
    }

    /**
     * Sets the sample rate of the incoming samples.
     */
    public void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Sets the sample rate of the incoming samples.
     * @param sampleRate in Hertz
     * @param channelFiltered true if the source applied the channel filter
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        float samplesPerSymbol = (float)sampleRate / DecodeConfigDPMR.SYMBOL_RATE;

        if(samplesPerSymbol <= 4.0f)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " +
                (DecodeConfigDPMR.SYMBOL_RATE * 4) + " Hz");
        }

        int decimation = 1;

        while(samplesPerSymbol >= 10.0)
        {
            decimation *= 2;
            samplesPerSymbol /= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        float decimatedSampleRate = (float)sampleRate / decimation;
        setDecimatedSampleRate(decimatedSampleRate);

        float[] taps = FilterFactory.getRootRaisedCosineInverseSincFilter(decimatedSampleRate,
            DecodeConfigDPMR.SYMBOL_RATE, RECEIVE_FILTER_ALPHA, 12, 4);
        mPulseShapingFilter = new RealFIRFilter(taps);
        setSymbolMagnitudeDelay(taps.length);

        ChannelSpecification channel = mConfig.getChannelSpecification();
        float[] basebandTaps = ChannelFilterDesigner.designRemezLowPass(decimatedSampleRate,
            channel.getPassFrequency(), channel.getStopFrequency());
        mBasebandFilterI = FilterFactory.getRealFilter(basebandTaps);
        mBasebandFilterQ = FilterFactory.getRealFilter(basebandTaps);
        mBasebandFilterSkipped = channelFiltered && decimation == 1;

        mDemodulator = FmDemodulatorFactory.getFmDemodulator();
        mSymbolProcessor.setSamplesPerSymbol(samplesPerSymbol);
        mMessageProcessor.setMessageListener(getMessageListener());
    }

    @Override
    public void receive(ComplexSamples samples)
    {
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

        float[] demodulated = mInverted ? mDemodulator.demodulate(q, i) : mDemodulator.demodulate(i, q);
        demodulated = mPulseShapingFilter.filter(demodulated);
        mSymbolProcessor.process(demodulated, null, null, magnitudes);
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
                mSymbolProcessor.resetBalance();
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
     * Debug listener that logs the messages and counts the valid and invalid messages.
     */
    public static class DebugListener implements Listener<IMessage>
    {
        private int mInvalidMessages;
        private int mValidMessages;

        public void log()
        {
            System.out.println("Invalid: " + mInvalidMessages + " Valid: " + mValidMessages);
        }

        @Override
        public void receive(IMessage message)
        {
            if(message instanceof DPMRMessage dpmr && !dpmr.isValid())
            {
                mInvalidMessages++;
                System.out.println("\t\t" + message);
            }
            else
            {
                if(message instanceof DPMRMessage)
                {
                    mValidMessages++;
                }

                System.out.println(message);
            }
        }
    }

    /**
     * Decodes a recording.  Arguments: recording path and optionally 'invert' for a spectrally inverted recording.
     */
    public static void main(String[] args)
    {
        //Default recording has a spectral inversion (I/Q swapped)
        String file = args.length > 0 ? args[0] :
            "/run/media/denny/T9/Recordings/dPMR/SDRSharp_20160101_231640Z_12kHz_IQ.wav";
        boolean invert = args.length > 1 ? args[1].equalsIgnoreCase("invert") : args.length == 0;

        DPMRDecoder decoder = new DPMRDecoder(new DecodeConfigDPMR());
        decoder.setInverted(invert);
        decoder.start();
        DebugListener listener = new DebugListener();
        decoder.setMessageListener(listener);

        try(ComplexWaveSource source = new ComplexWaveSource(new File(file), false))
        {
            source.setListener(buffer -> {
                Iterator<ComplexSamples> it = buffer.iterator();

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
            LOGGER.info("End of recording: " + ioe.getMessage());
        }

        listener.log();
    }
}
