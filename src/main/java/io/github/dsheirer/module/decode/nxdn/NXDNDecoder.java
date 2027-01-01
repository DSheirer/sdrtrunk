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

package io.github.dsheirer.module.decode.nxdn;

import com.google.common.eventbus.Subscribe;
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
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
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
 * NXDN Decoder for 4800, 9600 and Type-C/D systems.
 */
public class NXDNDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener, Listener<ComplexSamples>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(NXDNDecoder.class);
    //NXDN transmit filter root raised cosine roll-off
    private static final double RECEIVE_FILTER_ALPHA = 0.2;
    private final DecodeConfigNXDN mConfig;
    private final NXDNSymbolProcessor mSymbolProcessor;
    private final NXDNMessageFramer mMessageFramer;
    private final NXDNMessageProcessor mMessageProcessor;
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
        return DecoderType.NXDN;
    }

    /**
     * Constructs an instance
     * @param config for the decoder
     */
    public NXDNDecoder(DecodeConfigNXDN config)
    {
        mConfig = config;
        mMessageProcessor = new NXDNMessageProcessor(config);
        mMessageProcessor.setMessageListener(getMessageListener());
        mMessageFramer = new NXDNMessageFramer(mMessageProcessor, config.getTransmissionMode());
        mSymbolProcessor = new NXDNSymbolProcessor(this, mMessageFramer, config.getTransmissionMode());
    }

    /**
     * Preloads NXDN channel details passed from the control channel used to resolve channel frequency information
     * in traffic channel broadcast messaging.
     *
     * @param preloadData containing a DMR network configuration monitor.
     */
    @Subscribe
    public void preload(NXDNChannelInfoPreloadData preloadData)
    {
        if(mMessageProcessor != null)
        {
            mMessageProcessor.preload(preloadData);
        }
    }

    @Override
    public String getProtocolDescription()
    {
        return "NXDN " + mConfig.getTransmissionMode();
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, a low-pass between the pass and stop frequencies
     * of the transmission mode's channel specification, for a source that can apply it instead.  The taps are designed
     * at the sample rate as a float, as the decoder designs them.
     * @param sampleRate of the filter, at which the decoder doesn't decimate
     * @param passFrequency of the channel specification
     * @param stopFrequency of the channel specification
     * @param symbolRate of the transmission mode
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double sampleRate, double passFrequency,
                                                                      double stopFrequency, int symbolRate)
    {
        return new ChannelSpecification.ChannelFilter(sampleRate, passFrequency, stopFrequency,
            rate -> ChannelFilterDesigner.designRemezLowPass((float)rate, passFrequency, stopFrequency),
            rate -> isUndecimated(rate, symbolRate));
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

        float samplesPerSymbol = (float)sampleRate / mConfig.getTransmissionMode().getSymbolRate();

        if(samplesPerSymbol <= 4.0f)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " + (mConfig.getTransmissionMode().getSymbolRate() * 4) + " Hz");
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
                mConfig.getTransmissionMode().getSymbolRate(), RECEIVE_FILTER_ALPHA, rrcSymbolSpan,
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
     * Listener implementation used in the main method for offline demodulating an I/Q file..
     */
    public static class DebugListener implements Listener<IMessage>
    {
        private int mInvalidMessages;
        private int mValidMessages;
        private int mValidMessageBitErrors;

        public void log()
        {
            System.out.println("Invalid: " + mInvalidMessages + " Valid: " + mValidMessages + " Valid-Bit Errors: " + mValidMessageBitErrors);
        }

        @Override
        public void receive(IMessage message)
        {
            if(message instanceof NXDNMessage nxdn)
            {
                if(nxdn.isValid())
                {
                    System.out.println("BE:" + nxdn.getMessage().getCorrectedBitCount() + " " + nxdn);
                    mValidMessages++;
                    mValidMessageBitErrors += nxdn.getMessage().getCorrectedBitCount();
                }
                else
                {
                    System.out.println("\t\tBE:" + nxdn.getMessage().getCorrectedBitCount() + " " + nxdn);
                    mInvalidMessages++;
                }
            }
            else
            {
                System.out.println(message.toString());
            }
        }
    }

    public static void main(String[] args)
    {
        LOGGER.info("Starting ...");

        DecodeConfigNXDN config = null;
//        String directory = "D:\\Recordings\\NXDN\\"; //Windows
        String directory = "/run/media/denny/T9/Recordings/NXDN/"; //Linux

        //NXDN 9600 Channels
//        config = new DecodeConfigNXDN(TransmissionMode.M9600);
//        config.add(new ChannelFrequency(105, 451887500, 0));
//        String file = directory + "20251127_063701_451887500_Bush-NXDN-96_Sentinel-Heights_Control_45_baseband.wav";

        //Weird 938 MHz site in Springfield, VA that is all CRC errors.
//        String file = directory + "20260324_033833_938736125_SYSTEM_SITE_null_47_baseband.wav";

        //NXDN 4800 Channels
        config = new DecodeConfigNXDN(TransmissionMode.M4800);
//        String file = directory + "20251128_052514_150845000_MobileTech-NXDN-48_Fulton_Control_47_baseband.wav";
        //Lower SNR recordings
//        String file = directory + "20260430_023716_150867500_Mobiletech-Communications-(NXDN)_Pulaski_Pulaski_11_baseband.wav";
//        String file = directory + "20260430_023556_152982500_Mobiletech-Communications-(NXDN)_Manlius_Manlius_15_baseband.wav";

        //This traffic channel sample Has Sync Detects between 1,096,430 - 1,111,430 samples (decimated sample rate: 12,500 Hz)
//        String file = directory + "20260104_065056_153582500_Mobiletech-Communications-(NXDN)_Fulton_LCN-3_50_baseband.wav";
//        String file = directory + "20260104_065240_153582500_Mobiletech-Communications-(NXDN)_Fulton_LCN-3_50_baseband.wav";
//        String file = directory + "AceVentura Sample 1/20260122_071724_154987500_SCFR_SITE_null_1_baseband.wav";
//        String file = directory + "AceVentura Sample 2/20260122_073239_154987500_SCFR_SITE_null_1_baseband.wav";
        String file = directory + "20260322_063443_150845000_Mobiletech-Communications-(NXDN)_Fulton_Fulton_2_baseband.wav";


        //Type-D Channels
//        config = new DecodeConfigNXDN(TransmissionMode.TYPE_D);
//        String file = directory + "Type C and D/Action Radio Hennepin tadscottsmith/20260402_152326_464125000_Action-Radio---Hennepin_LCN-1_103_baseband.wav";
//        String file = directory + "Type C and D/Action Radio Hennepin 2 tadscottsmith/recordings/20260330_221120_464650000_Action-Radio_Hennepin_LCN-4_92_baseband.wav";
//        String file = directory + "Type C and D/20260314_091952_451775000_Heimes_Omaha_TYPE_D_114_baseband.wav";
//        String file = directory + "Type C and D/20260318_034719_452675000_Heimes_Omaha_TYPE_D_0_baseband.wav";
//        String file = directory + "Type C and D/20260320_065339_451450000_Heimes_Omaha_TYPE_D_0_baseband.wav";

        //This file has PPM mis-adjusted by 8.0 to test for equalizer balance
//        String file = directory + "20260119_044740_150845000_Mobiletech-Communications-(NXDN)_Oswego_Control_2_baseband.wav";

        System.out.println("Processing File: " + file);
        boolean autoReplay = false;

        NXDNDecoder decoder = new NXDNDecoder(config);
        decoder.start();

        DebugListener listener = new DebugListener();
        decoder.setMessageListener(listener);

        try(ComplexWaveSource source = new ComplexWaveSource(new File(file), autoReplay))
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
            System.out.println("Recording File Sample Rate: " + source.getSampleRate());

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(IOException ioe)
        {
            LOGGER.error("Error", ioe);
        }

        listener.log();

        LOGGER.info("Finished");
    }
}
