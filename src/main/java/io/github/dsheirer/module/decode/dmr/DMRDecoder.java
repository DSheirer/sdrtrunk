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

package io.github.dsheirer.module.decode.dmr;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.dmr.audio.DMRAudioModule;
import io.github.dsheirer.module.decode.dmr.message.DMRBurst;
import io.github.dsheirer.module.decode.dmr.message.DMRMessage;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessageWithLinkControl;
import io.github.dsheirer.module.decode.dmr.message.data.lc.LCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.FullLCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.shorty.ShortLCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.terminator.Terminator;
import io.github.dsheirer.settings.Settings;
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
import java.text.DecimalFormat;
import java.util.Iterator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DMR 4FSK decoder.
 *
 * Processes the sample stream using an FM demodulator and a root raised cosine receive filter matched to the DMR
 * transmit filter.  The demodulated sample stream is processed by the DMRSymbolProcessor (C4FM symbol processor)
 * at each symbol time interval using a primary and a lagging soft sync detector.  The sync detectors use correlation
 * of the demodulated soft symbols with all known sync patterns to detect the sync and align the symbol timing and
 * constellation gain and balance.  Once the symbol processor has fingerprinted the channel type, it optimizes sync
 * detection for one of three detected modes (BASE, MOBILE or DIRECT) to reduce sync correlation workload.
 *
 * The DMRMessageFramer receives sync detections from the soft symbol processor and buffers symbols from the start of
 * the burst through the sync so that the full burst can be framed once the sync is detected.
 *
 * For Direct Mode where one timeslot is empty, the symbol message framer uses two message burst buffers that alternate
 * for each burst so that one buffer tracks the active timeslot and the other buffer tracks the empty timeslot to
 * ensure accurate burst detection and tracking.
 *
 * The DMRMessageProcessor processes messages from the message framer to extract and reassemble link control and
 * embedded link control parameters.
 */
public class DMRDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener, Listener<ComplexSamples>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DMRDecoder.class);
    private static final DecimalFormat DECIMAL_FORMAT = new DecimalFormat("#.##");
    private static final int SYMBOL_RATE = 4800;
    //DMR transmit filter is a root raised cosine with 0.2 roll-off, so the receive filter is a matched RRC filter.
    private static final double RECEIVE_FILTER_ALPHA = 0.2;
    private static final int RECEIVE_FILTER_SYMBOL_SPAN = 12;
    private static final double BASEBAND_FILTER_PASS_BAND = 5100.0; //Hertz
    private static final double BASEBAND_FILTER_STOP_BAND = 6500.0; //Hertz
    private static final double CHANNEL_FILTER_SAMPLE_RATE = 25000.0; //Hertz
    private IDemodulator mDemodulator;
    private final DMRMessageFramer mMessageFramer;
    private final DMRSymbolProcessor mSymbolProcessor;
    private final DMRMessageProcessor mMessageProcessor;
    private IRealFilter mBasebandFilterI;
    private IRealFilter mBasebandFilterQ;
    /**
     * The source has applied the baseband filter (getChannelFilter()) and there's no decimation, so the configured
     * baseband filter isn't applied.  A null filter still means the decoder isn't configured.
     */
    private boolean mBasebandFilterSkipped;
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mReceiveFilter;

    /**
     * Constructs an instance
     * @param config for the DMR decoder
     */
    public DMRDecoder(DecodeConfigDMR config, boolean isTrafficChannel)
    {
        DMRCrcMaskManager crcMaskManager = new DMRCrcMaskManager(config.getIgnoreCRCChecksums());
        mMessageFramer = new DMRMessageFramer(crcMaskManager);
        mSymbolProcessor = new DMRSymbolProcessor(this, mMessageFramer);
        mMessageProcessor = new DMRMessageProcessor(config, crcMaskManager);
        mMessageProcessor.setMessageListener(getMessageListener());
        setSampleRate(25000.0);

        if(isTrafficChannel)
        {
            mSymbolProcessor.setBaseStationMode(true);
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DMR;
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation, for a source that can apply it instead.  At the
     * filter's sample rate the decoder doesn't decimate.  The taps are designed at the sample rate as a float, as the
     * decoder designs them.
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter()
    {
        return new ChannelSpecification.ChannelFilter(CHANNEL_FILTER_SAMPLE_RATE, BASEBAND_FILTER_PASS_BAND,
            BASEBAND_FILTER_STOP_BAND, sampleRate -> FilterFactory.getRemezLowPass((float)sampleRate,
            BASEBAND_FILTER_PASS_BAND, BASEBAND_FILTER_STOP_BAND), DMRDecoder::isUndecimated);
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it.
     */
    private static boolean isUndecimated(double sampleRate)
    {
        float samplesPerSymbol = (float)sampleRate / SYMBOL_RATE;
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
     * (getChannelFilter()) at this sample rate, so that the baseband filter is skipped when there's no decimation.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mBasebandFilterSkipped = false;

        float samplesPerSymbol = (float)sampleRate / SYMBOL_RATE;

        if(samplesPerSymbol <= 4.0f)
        {
            throw new IllegalArgumentException("Sample rate [" + sampleRate + "] must be at least " + (SYMBOL_RATE * 4) + " Hz");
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

        //Receive filter: root raised cosine matched to the DMR transmit filter, normalized to unity gain at DC.
        float[] receiveFilterTaps = FilterFactory.getRootRaisedCosineFilter(decimatedSampleRate, SYMBOL_RATE,
                RECEIVE_FILTER_ALPHA, RECEIVE_FILTER_SYMBOL_SPAN);
        mReceiveFilter = new RealFIRFilter(receiveFilterTaps);
        setSymbolMagnitudeDelay(receiveFilterTaps.length);

        float[] basebandTaps = FilterFactory.getRemezLowPass(decimatedSampleRate, BASEBAND_FILTER_PASS_BAND,
                BASEBAND_FILTER_STOP_BAND);
        mBasebandFilterI = FilterFactory.getRealFilter(basebandTaps);
        mBasebandFilterQ = FilterFactory.getRealFilter(basebandTaps);

        //Skip the baseband filter when the source has applied it (getChannelFilter()) and there's no decimation
        mBasebandFilterSkipped = channelFiltered && decimation == 1;

        mDemodulator = FmDemodulatorFactory.getFmDemodulator();
        mSymbolProcessor.setSamplesPerSymbol(samplesPerSymbol);
        mMessageFramer.setListener(mMessageProcessor);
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
        demodulated = mReceiveFilter.filter(demodulated);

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
    public String getProtocolDescription()
    {
        return "DMR";
    }

    @Override
    public void start()
    {
        super.start();
        mMessageFramer.start();
    }

    @Override
    public void stop()
    {
        super.stop();
        mMessageFramer.stop();
        mSymbolProcessor.dispose();
    }

    /**
     * Process source events
     */
    private void process(SourceEvent sourceEvent)
    {
        if(sourceEvent != null)
        {
            switch(sourceEvent.getEvent())
            {
                case NOTIFICATION_FREQUENCY_CHANGE:
                    mSymbolProcessor.resetBalance();
                    break;
                case NOTIFICATION_FREQUENCY_CORRECTION_CHANGE:
                    //Tuner PPM changes are small (auto-PPM steps are <= 10 Hz) and the symbol processor balance tracks
                    //the change.  Resetting drops the symbol processor synchronization, and the symbol timing tracking
                    //with it, until the next sync detection, which costs messages on channels with long sync intervals
                    //(ie P25 voice).
                    break;
                case NOTIFICATION_SAMPLE_RATE_CHANGE:
                    setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
                    break;
            }
        }
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    public static void main(String[] args)
    {
        LOGGER.info("Starting ...");

        //        String directory = "D:\\DQPSK Equalizer Research\\"; //Windows
        String directory = "/run/media/denny/T9/DQPSK Equalizer Research/"; //Linux
//        String file = directory + "DMR_1_CAPPLUS.wav";
//        String file = directory + "DMR_2_CAPPLUS.wav";
//        String file = directory + "DMR_3_CAPPLUS.wav";
//        String file = directory + "20230819_064211_451250000_SaiaNet_Syracuse_Control_29_baseband.wav";
//        String file = directory + "20230819_064344_454575000_JPJ_Communications_(DMR)_Madison_Control_28_baseband.wav";
//        String file = directory + "DMR_4_20241213_Saianet.wav";
//        String file = directory + "DMR_5_20241217_031219_451425000_SaiaNet_Onondaga_SaiaNet_Control_1_baseband.wav";
//        String file = directory + "DMR_6_20241217_031511_451425000_SaiaNet_Onondaga_SaiaNet_Control_50_baseband.wav";
//        String file = directory + "DMR_7_20241217_031651_451250000_SaiaNet_Onondaga_SaiaNet_Control_50_baseband.wav";
//        String file = directory + "DMR_8_20241217_031845_461662500_SaiaNet_(Tier_III)_Onondaga_Control_25_baseband.wav";
        String file = directory + "DMR_9_CAPPLUS_encrypted_American_Airlines_Maricopa_Control_29_baseband.wav";
//        String file = directory + "DMR_10_CAP_ENCRYPTED_20241222_035408_935487500_American_Airlines_Maricopa_Control_1_baseband.wav";
//        String file = directory + "DMR_12_20250420_061639_451250000_SaiaNet_Onondaga_SaiaNet-Control_1_baseband.wav";
//        String file = directory + "DMR_17_20250516_053150_451425000_SaiaNet_Onondaga_SaiaNet-Control_1_baseband.wav";
//        String file = directory + "DMR_19_POLY_2CHAN_20250611_032038_451250000_SaiaNet_Onondaga_SaiaNet-Control_1_baseband.wav";

        boolean autoReplay = false;

        DMRDecoder decoder = new DMRDecoder(new DecodeConfigDMR(), false);
        decoder.start();

        Settings settings = new Settings();
        DMRAudioModule audio1 = new DMRAudioModule(settings, new AliasList(""), DMRMessage.TIMESLOT_1);
        DMRAudioModule audio2 = new DMRAudioModule(settings, new AliasList(""), DMRMessage.TIMESLOT_2);

        decoder.setMessageListener(new Listener<>()
        {
            private long mBitCounter = 1;
            private int mBitErrorCounter;
            private int mValidMessageCounter;
            private int mTotalMessageCounter;

            @Override
            public void receive(IMessage iMessage)
            {
                int errors = 0;

                if(iMessage.getTimeslot() == DMRMessage.TIMESLOT_1)
                {
                    audio1.receive(iMessage);
                }
                if(iMessage.getTimeslot() == DMRMessage.TIMESLOT_2)
                {
                    audio2.receive(iMessage);
                }

                if(iMessage instanceof DMRBurst burst)
                {
                    mBitCounter += 288;
                    errors = burst.getMessage().getCorrectedBitCount();
                    mTotalMessageCounter++;

                    if(burst.isValid())
                    {
                        mBitErrorCounter += Math.max(errors, 0);
                        mValidMessageCounter++;
                    }
                }
                else if(iMessage instanceof LCMessage lcw)
                {
                    mTotalMessageCounter++;
                    errors = lcw.getMessage().getCorrectedBitCount();
                    if(lcw.isValid())
                    {
                        mBitErrorCounter += errors;
                        mValidMessageCounter++;
                    }
                }

                double bitErrorRate = (double)mBitErrorCounter / (double)mBitCounter * 100.0;

                boolean logFLC = false;
                boolean logSLC = false;
                boolean logCACH = false;
                boolean logIdles = false;
                boolean logEverything = true;

                if(iMessage instanceof SyncLossMessage)
                {
                    int a = 0;
                }

                if(!logEverything && logFLC)
                {
                    if(iMessage instanceof FullLCMessage)
                    {
                        System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                    }
                    else if(iMessage instanceof Terminator terminator)
                    {
                        System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                    }
                    else if(iMessage instanceof DataMessageWithLinkControl)
                    {
                        System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                    }
                }

                if(!logEverything && logCACH && iMessage instanceof DMRBurst burst && burst.hasCACH())
                {
                    System.out.println("CACH:" + burst.getCACH());
                }

                if(!logEverything && logSLC && iMessage instanceof ShortLCMessage)
                {
                    System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                }

                if(logEverything)
                {
                    System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                }

                if(!logEverything && logIdles && iMessage instanceof SyncLossMessage)
                {
                    System.out.println(">>MESSAGE: TS" + iMessage.getTimeslot() + " " + iMessage + " \t\t[" + errors + " | " + mBitErrorCounter + " | Valid:" + mValidMessageCounter + " Total:" + mTotalMessageCounter + " Msgs] Rate [" + DECIMAL_FORMAT.format(bitErrorRate) + " %]");
                }
            }
        });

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

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(IOException ioe)
        {
            LOGGER.error("Error", ioe);
        }

        LOGGER.info("Finished");
    }
}
