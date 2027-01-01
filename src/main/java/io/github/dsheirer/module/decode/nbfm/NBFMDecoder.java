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
package io.github.dsheirer.module.decode.nbfm;

import io.github.dsheirer.audio.AbstractAudioFilter;
import io.github.dsheirer.audio.AudioGainFilter;
import io.github.dsheirer.audio.HighPassAudioFilter;
import io.github.dsheirer.audio.NoiseReductionAudioFilter;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.IDecoderStateEventProvider;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.iir.DeemphasisFilter;
import io.github.dsheirer.dsp.filter.resample.RealResampler;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.dsp.squelch.INoiseSquelchController;
import io.github.dsheirer.dsp.squelch.NoiseSquelch;
import io.github.dsheirer.dsp.squelch.NoiseSquelchState;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.SquelchControlDecoder;
import io.github.dsheirer.module.decode.squelch.SquelchCodeState;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSMessage;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import io.github.dsheirer.module.decode.squelch.SquelchDecoderConfig;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSDetector;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import io.github.dsheirer.module.decode.tonealert.StationAlertHeartbeat;
import io.github.dsheirer.module.decode.tonealert.StationAlertLog;
import io.github.dsheirer.module.decode.tonealert.StationAlertMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertRecorder;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneOutMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneTracker;
import io.github.dsheirer.module.decode.tonealert.StationAlertTransmissionRecorder;
import io.github.dsheirer.module.decode.tonealert.ToneAlertGate;
import io.github.dsheirer.module.decode.tonealert.TwoToneDetector;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.sample.real.IRealBufferProvider;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.function.Supplier;

/**
 * NBFM decoder with integrated noise squelch, channel-level squelch tone decoders.
 *
 */
public class NBFMDecoder extends SquelchControlDecoder implements ISourceEventListener, IComplexSamplesListener,
        Listener<ComplexSamples>, IRealBufferProvider, IDecoderStateEventProvider, INoiseSquelchController
{
    private final static Logger mLog = LoggerFactory.getLogger(NBFMDecoder.class);
    private static final double DEMODULATED_AUDIO_SAMPLE_RATE = 8000.0;
    private final IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private final SourceEventProcessor mSourceEventProcessor = new SourceEventProcessor();
    private final NoiseSquelch mNoiseSquelch;
    private IRealFilter mIBasebandFilter;
    private IRealFilter mQBasebandFilter;
    /**
     * The source has applied the channel filter (getChannelFilter()) and there's no decimation, so the configured
     * channel filter isn't applied.  A null filter still means the decoder isn't configured.
     */
    private boolean mBasebandFilterSkipped;
    private IRealDecimationFilter mIDecimationFilter;
    private IRealDecimationFilter mQDecimationFilter;
    private Listener<float[]> mResampledBufferListener;
    private Listener<DecoderStateEvent> mDecoderStateEventListener;
    private RealResampler mResampler;
    private final double mChannelBandwidth;
    private boolean mSquelchDecoderEnabled = false;
    private List<CTCSSCode> mConfiguredCTCSSCodes = new ArrayList<>();
    private Set<DCSCode> mConfiguredDCSCodes = new HashSet<>();
    private CTCSSDetector mCTCSSDetector = null;
    private DCSDecoder mDCSDetector = null;
    private boolean mMute = true;
    private ToneAlertGate mToneAlertGate;
    private StationAlertRecorder mStationAlertRecorder;
    private StationAlertTransmissionRecorder mTransmissionRecorder;
    private List<AbstractAudioFilter> mRecordingFilters;
    private boolean mRecordingFiltersReset;
    private double mInputSampleRate;
    private double mStreamMilliseconds;
    private boolean mToneAlertErrorLogged;
    private boolean mRecorderErrorLogged;

    /**
     * Constructs an instance
     *
     * @param config to setup the NBFM decoder and noise squelch control.
     */
    public NBFMDecoder(DecodeConfigNBFM config)
    {
        this(config, "NBFM", StationAlertLog::getDefault);
    }

    /**
     * Constructs an instance
     *
     * @param config to setup the NBFM decoder and noise squelch control.
     * @param channelName for station alert page recordings
     */
    public NBFMDecoder(DecodeConfigNBFM config, String channelName)
    {
        this(config, channelName, StationAlertLog::getDefault);
    }

    /**
     * Constructs an instance
     *
     * @param config to setup the NBFM decoder and noise squelch control.
     * @param channelName for station alert page recordings
     * @param stationAlertLog that saves station alert page recordings, only used when the station alert is enabled
     */
    public NBFMDecoder(DecodeConfigNBFM config, String channelName, Supplier<StationAlertLog> stationAlertLog)
    {
        super(config);

        //Save channel bandwidth to setup channel baseband filter.
        mChannelBandwidth = config.getBandwidth().getValue();
        mNoiseSquelch = new NoiseSquelch(config.getSquelchNoiseOpenThreshold(), config.getSquelchNoiseCloseThreshold(),
                config.getSquelchHysteresisOpenThreshold(), config.getSquelchHysteresisCloseThreshold());

         // Configure squelch code decoders
        configureSquelchDecoders(config);
        configureToneAlert(config, channelName, stationAlertLog);

        // Audio pipeline: NoiseSquelch -> Resampler -> CTCSS or DCS or station alert -> 1200 baud decoders -> HPF ->
        // De-emphasis -> gain -> Output

        mNoiseSquelch.setAudioListener(audio -> {
            // if squelch is closing (it hasn't propagated yet to mute the audio)
            //  call the resampler with lastBatch set to true. This will zero pad the input buffer and ensure
            //  the output buffer gets emptied.
            if(mNoiseSquelch.isSquelched())
            {
                mResampler.resample(audio, true);
            }
            else
            {
                mResampler.resample(audio);     // this method will set lastBatch to false
                if (!mSquelchDecoderEnabled)
                {
                    notifyCallContinuation();
                }
            }
        });

        //Notify the decoder state of call starts and ends.  With station alert, every transmission is a call and the
        //station alert gate only mutes its audio until a page.
        mNoiseSquelch.setSquelchStateListener(squelchState -> {
            if(squelchState == SquelchState.SQUELCH && mToneAlertGate != null)
            {
                mToneAlertGate.carrierLost();
            }

            if(squelchState == SquelchState.SQUELCH && !mSquelchDecoderEnabled)
            {
                notifyCallEnd();
            }
            else
            {
                // When tone filtering is enabled, delay call start until tone is matched.
                // The call start will be triggered from ctcssDetected/dcsDetected instead.
                if(!mSquelchDecoderEnabled)
                {
                    notifyCallStart();
                }
            }
        });
    }

    /**
     * Configures the set of allowed codes from the channel decode configuration
     */
    private void configureSquelchDecoders(DecodeConfigNBFM config)
    {
        mSquelchDecoderEnabled = config.isSquelchDecoderEnabled();

        if(mSquelchDecoderEnabled)
        {
            // at the present time, only a single decoder per channel is configured, however the playlist and other
            //  storage allows for multiple decoders per channel
            List<SquelchDecoderConfig> decoders = config.getSquelchDecoders();
            for(SquelchDecoderConfig decoder : decoders)
            {
                if(!decoder.isValid())
                {
                    continue;
                }
                switch(decoder.getSquelchType())
                {
                    case CTCSS:
                        CTCSSCode ctcss = decoder.getCTCSSCode();
                        if(ctcss != null && ctcss != CTCSSCode.UNKNOWNH)
                        {
                            mConfiguredCTCSSCodes.add(ctcss);
                        }
                        break;
                    case DCS:
                        DCSCode dcs = decoder.getDCSCode();
                        if(dcs != null)
                        {
                            mConfiguredDCSCodes.add(dcs);
                        }
                        break;
                }
            }

            // If we configured tone filtering but have no valid tones, disable it
            if(mConfiguredCTCSSCodes.isEmpty() && mConfiguredDCSCodes.isEmpty())
            {
                mLog.warn("Tone filtering enabled but no valid CTCSS/DCS codes configured — disabling tone filter");
                mSquelchDecoderEnabled = false;
            }
            else
            {
                // Create CTCSS detector if we have CTCSS codes to detect
                if(!mConfiguredCTCSSCodes.isEmpty())
                {
                    mCTCSSDetector = new CTCSSDetector(mConfiguredCTCSSCodes, config.isCtcssFineResolution());
                }

                // Create DCS detector if we have DCS codes to detect
                if(!mConfiguredDCSCodes.isEmpty())
                {
                    mDCSDetector = new DCSDecoder(mConfiguredDCSCodes);
                }
            }
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.NBFM;
    }

    /**
     * Decode configuration for this decoder.
     * @return configuration
     */
    @Override
    public DecodeConfigNBFM getDecodeConfiguration()
    {
        return (DecodeConfigNBFM)super.getDecodeConfiguration();
    }

    /**
     * Register the noise squelch state listener.  This will normally be a GUI noise squelch state view/controller.
     * @param listener to receive states or pass null to de-register a listener.
     */
    @Override
    public void setNoiseSquelchStateListener(Listener<NoiseSquelchState> listener)
    {
        mNoiseSquelch.setNoiseSquelchStateListener(listener);
    }

    /**
     * Applies new open and close noise threshold values for the noise squelch.
     * @param open for the open noise variance calculation in range 0.1 - 0.5 where open <= close value.
     * @param close for the close noise variance calculation. in range 0.1 - 0.5 where close >= open.
     */
    @Override
    public void setNoiseThreshold(float open, float close)
    {
        mNoiseSquelch.setNoiseThreshold(open, close);

        //Update the channel configuration and schedule a playlist save.
        getDecodeConfiguration().setSquelchNoiseOpenThreshold(open);
        getDecodeConfiguration().setSquelchNoiseCloseThreshold(close);
    }

    /**
     * Sets the open and close hysteresis thresholds in units of 10 milliseconds.
     * @param open in range 1-10, recommend: 4 where open <= close
     * @param close in range 1-10, recommend: 6 where close >= open.
     */
    @Override
    public void setHysteresisThreshold(int open, int close)
    {
        mNoiseSquelch.setHysteresisThreshold(open, close);
        getDecodeConfiguration().setSquelchHysteresisOpenThreshold(open);
        getDecodeConfiguration().setSquelchHysteresisCloseThreshold(close);
    }

    /**
     * Sets the squelch override state to temporarily bypass/override squelch control and pass all audio.
     * @param override (true) or (false) to turn off squelch override.
     */
    @Override
    public void setSquelchOverride(boolean override)
    {
        mNoiseSquelch.setSquelchOverride(override);
    }

    /**
     * Implements the ISourceEventListener interface
     */
    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return mSourceEventProcessor;
    }

    /**
     * Module interface methods - unused.
     */
    @Override
    public void reset() {}

    @Override
    public void start() {}

    @Override
    public void stop()
    {
        if(mStationAlertRecorder != null)
        {
            try
            {
                mStationAlertRecorder.finish();

                if(mTransmissionRecorder != null)
                {
                    mTransmissionRecorder.end();
                }
            }
            catch(RuntimeException e)
            {
                logRecorderError(e);
            }
        }
    }

    /**
     * Configures the two-tone station alert gate, which replaces CTCSS/DCS squelch filtering for the channel.
     */
    private void configureToneAlert(DecodeConfigNBFM config, String channelName,
                                    Supplier<StationAlertLog> stationAlertLog)
    {
        if(!config.isToneAlertConfigured())
        {
            return;
        }

        if(mSquelchDecoderEnabled)
        {
            mLog.warn("Station alert is enabled - ignoring the channel CTCSS/DCS squelch filter");
            mSquelchDecoderEnabled = false;
            mCTCSSDetector = null;
            mDCSDetector = null;
        }

        List<io.github.dsheirer.module.decode.tonealert.StationAlertToneSet> toneSets = config.getConfiguredToneSets();
        mToneAlertGate = ToneAlertGate.create(toneSets, config.getToneAlertTolerance(), config.getToneAlertHoldSeconds(),
            new ToneAlertGate.CallControl()
            {
                //The noise squelch starts and ends the calls; the gate only mutes the audio
                @Override
                public void callStart()
                {
                }

                @Override
                public void callContinuation()
                {
                }

                @Override
                public void callEnd()
                {
                }
            }, () -> (long)mStreamMilliseconds);

        String tones = toneSets.getFirst().getDescription();
        mRecordingFilters = createAudioFilters(config);
        String channel = channelName != null && !channelName.isBlank() ? channelName : "NBFM";
        StationAlertLog log = stationAlertLog.get();
        mStationAlertRecorder = new StationAlertRecorder(channel, tones, log,
            System::currentTimeMillis, new StationAlertRecorder.Listener()
            {
                @Override
                public void pageDetected(long time, String fileName, int pages)
                {
                    getMessageListener().receive(new StationAlertMessage(time, StationAlertMessage.State.DETECTED,
                        mToneAlertGate.getDescription(), fileName, pages, 0));
                }

                @Override
                public void pageSaved(StationAlertLog.Page page, String fileName)
                {
                    getMessageListener().receive(new StationAlertMessage(System.currentTimeMillis(),
                        StationAlertMessage.State.SAVED, page.tones(), fileName, page.pages(), page.seconds()));
                }
            }, config.getToneAlertPreRollSeconds() * 1000);
        mToneAlertGate.setPageListener(() -> mStationAlertRecorder.pageDetected(mToneAlertGate.getDescription()));

        if(config.isToneAlertRecordTransmissions())
        {
            mTransmissionRecorder = new StationAlertTransmissionRecorder(channel, log, System::currentTimeMillis);
        }

        StationAlertToneTracker toneTracker = new StationAlertToneTracker(channel, toneSets,
            config.getToneAlertTolerance(), System::currentTimeMillis,
            () -> mTransmissionRecorder != null ? mTransmissionRecorder.getFileName() : "", log::saveTone);
        toneTracker.setToneOutListener(toneOut -> getMessageListener().receive(new StationAlertToneOutMessage(toneOut)));
        mToneAlertGate.setBlockListener(toneTracker);
    }

    /**
     * Channel audio filters from the configuration: high-pass, de-emphasis, automatic level control and noise
     * reduction.  The filters keep state, so each user needs its own list.
     */
    public static List<AbstractAudioFilter> createAudioFilters(DecodeConfigNBFM config)
    {
        List<AbstractAudioFilter> filters = new ArrayList<>();

        if(config.isAudioFilter())
        {
            filters.add(new HighPassAudioFilter());
        }

        if(config.getDeemphasis() != null && config.getDeemphasis() != DeemphasisMode.NONE)
        {
            filters.add(new DeemphasisFilter(8000, (float)config.getDeemphasis().getCutoff(), 1.0f));
        }

        if(config.isAudioALC())
        {
            filters.add(new AudioGainFilter(1, 10, 0.90f));
        }

        //Last: its noise profile is set for audio at the ALC level
        if(config.isAudioNoiseReduction())
        {
            filters.add(new NoiseReductionAudioFilter());
        }

        return filters;
    }

    /**
     * Gives the page and transmission recorders the channel audio, filtered like the audio that plays.
     */
    private void record(float[] resampled)
    {
        try
        {
            mRecordingFiltersReset = false;
            float[] audio = Arrays.copyOf(resampled, resampled.length);

            for(AbstractAudioFilter filter : mRecordingFilters)
            {
                audio = filter.filter(audio);
            }

            mStationAlertRecorder.audio(audio, (long)mStreamMilliseconds);

            if(mTransmissionRecorder != null)
            {
                mTransmissionRecorder.audio(audio);
            }
        }
        catch(RuntimeException e)
        {
            logRecorderError(e);
        }
    }

    private void logRecorderError(RuntimeException e)
    {
        if(!mRecorderErrorLogged)
        {
            mRecorderErrorLogged = true;
            mLog.error("Station alert - page recording error", e);
        }
    }

    /**
     * Broadcasts the demodulated, resampled to 8 kHz audio samples to the registered listener.
     *
     * @param demodulatedSamples to broadcast
     */
    protected void broadcast(float[] demodulatedSamples)
    {
        if(mResampledBufferListener != null)
        {
            mResampledBufferListener.receive(demodulatedSamples);
        }
    }

    /**
     * Implements the IRealBufferProvider interface to register a listener for demodulated audio samples.
     *
     * @param listener to receive demodulated, resampled audio sample buffers.
     */
    @Override
    public void setBufferListener(Listener<float[]> listener)
    {
        mResampledBufferListener = listener;
    }

    /**
     * Implements the IRealBufferProvider interface to deregister a listener from receiving demodulated audio samples.
     */
    @Override
    public void removeBufferListener()
    {
        mResampledBufferListener = null;
    }

    /**
     * Implements the IComplexSampleListener interface to receive a stream of complex sample buffers.
     */
    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    /**
     * Implements the Listener<ComplexSample> interface to receive a stream of complex I/Q sample buffers
     */
    @Override
    public void receive(ComplexSamples samples)
    {
        if(mIDecimationFilter == null || mQDecimationFilter == null)
        {
            throw new IllegalStateException("NBFM demodulator module must receive a sample rate change source event " +
                    "before it can process complex sample buffers");
        }

        mStreamMilliseconds += samples.i().length * 1000.0 / mInputSampleRate;

        float[] decimatedI = mIDecimationFilter.decimateReal(samples.i());
        float[] decimatedQ = mQDecimationFilter.decimateReal(samples.q());

        float[] filteredI = mBasebandFilterSkipped ? decimatedI : mIBasebandFilter.filter(decimatedI);
        float[] filteredQ = mBasebandFilterSkipped ? decimatedQ : mQBasebandFilter.filter(decimatedQ);

        float[] demodulated = mDemodulator.demodulate(filteredI, filteredQ);
        /**
         * The following call completes a series of tasks:
         *  - determines noise squelch states
         *  - resamples audio via the squelch listener
         *  - processes resample audio for squelch decoders via the resampler listener
         *  - broadcasts audio to downstream registered listeners, such as audioModule as determined by DecoderFactory
         */
        mNoiseSquelch.process(demodulated);

        //Once we process the sample buffer, if the ending state is squelch closed, update the decoder state that we
        // are idle.
        if(mNoiseSquelch.isSquelched())
        {
            notifyIdle();
        }

        if(mToneAlertGate != null)
        {
            StationAlertHeartbeat.samplesProcessed();

            try
            {
                mStationAlertRecorder.update(mToneAlertGate.isHeldOpen());

                if(mNoiseSquelch.isSquelched())
                {
                    if(mTransmissionRecorder != null)
                    {
                        mTransmissionRecorder.end();
                    }

                    if(!mRecordingFiltersReset)
                    {
                        mRecordingFiltersReset = true;

                        for(AbstractAudioFilter filter : mRecordingFilters)
                        {
                            filter.reset();
                        }
                    }
                }
            }
            catch(RuntimeException e)
            {
                logRecorderError(e);
            }
        }
    }

    /**
     * Broadcasts a call start state event
     */
    private void notifyCallStart()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.START, State.CALL, 0));
    }

    /**
     * Broadcasts a call continuation state event
     */
    private void notifyCallContinuation()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.CONTINUATION, State.CALL, 0));
    }

    /**
     * Broadcasts a call end state event
     */
    private void notifyCallEnd()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.END, State.CALL, 0));
    }

    /**
     * Broadcasts an idle notification
     */
    private void notifyIdle()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.CONTINUATION, State.IDLE, 0));
    }

    /**
     * Broadcasts the decoder state event to an optional registered listener
     */
    private void broadcast(DecoderStateEvent event)
    {
        if(mDecoderStateEventListener != null)
        {
            mDecoderStateEventListener.receive(event);
        }
    }

    /**
     * Sets the decoder state listener
     */
    @Override
    public void setDecoderStateListener(Listener<DecoderStateEvent> listener)
    {
        mDecoderStateEventListener = listener;
    }

    /**
     * Removes the decoder state event listener
     */
    @Override
    public void removeDecoderStateListener()
    {
        mDecoderStateEventListener = null;
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation for the channel bandwidth (see
     * ChannelFilterDesigner), for a source that can apply it instead.  At the filter's sample rate the decoder doesn't
     * decimate.
     * @param bandwidth of the channel in hertz
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(int bandwidth)
    {
        return new ChannelSpecification.ChannelFilter(bandwidth > 12500 ? 50000.0 : 25000.0, bandwidth * .4,
            bandwidth * .5, sampleRate -> ChannelFilterDesigner.design(sampleRate, bandwidth),
            sampleRate -> isUndecimated(sampleRate, bandwidth));
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it, for the channel bandwidth.
     */
    private static boolean isUndecimated(double sampleRate, double channelBandwidth)
    {
        return sampleRate / 2 < channelBandwidth * 2 && sampleRate >= 2.0 * channelBandwidth;
    }

    /**
     * Updates the decoder to process complex sample buffers at the specified sample rate.
     * @param sampleRate of the incoming complex sample buffer stream.
     */
    private void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Updates the decoder to process complex sample buffers at the specified sample rate.
     * @param sampleRate of the incoming complex sample buffer stream.
     * @param channelFiltered true if the source has already applied this decoder's channel filter
     * (getChannelFilter()) at this sample rate, so that the channel filter is skipped when there's no decimation.
     */
    private void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mBasebandFilterSkipped = false;
        mInputSampleRate = sampleRate;
        int decimationRate = 0;
        double decimatedSampleRate = sampleRate;

        if(sampleRate / 2 >= (mChannelBandwidth * 2))
        {
            decimationRate = 2;

            while(sampleRate / decimationRate / 2 >= (mChannelBandwidth * 2))
            {
                decimationRate *= 2;
            }
        }

        if(decimationRate > 0)
        {
            decimatedSampleRate /= decimationRate;
        }

        mIDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);
        mQDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);

        if((decimatedSampleRate < (2.0 * mChannelBandwidth)))
        {
            throw new IllegalStateException(getDecoderType().name() + " demodulator with channel bandwidth [" + mChannelBandwidth + "] requires a channel sample rate of [" + (2.0 * mChannelBandwidth + "] - sample rate of [" + decimatedSampleRate + "] is not supported"));
        }

        float[] coefficients = ChannelFilterDesigner.design(decimatedSampleRate, mChannelBandwidth);

        mNoiseSquelch.setSampleRate(decimatedSampleRate, coefficients);

        mIBasebandFilter = FilterFactory.getRealFilter(coefficients);
        mQBasebandFilter = FilterFactory.getRealFilter(coefficients);

        //Skip the channel filter when the source has applied it (getChannelFilter()) and there's no decimation.  The
        //noise squelch is normalized to the decoder's own channel filter, which a source's channel filter matches.
        mBasebandFilterSkipped = channelFiltered && decimationRate == 0;

        mResampler = new RealResampler(decimatedSampleRate, DEMODULATED_AUDIO_SAMPLE_RATE, 4192, 512);

        mResampler.setListener(NBFMDecoder.this::processResampledAudio);

    }

    /**
     * Process the Resampled audio for squelch decoding.  This also where audio is muted if no tone code match.
     * @param resampled audio buffer
     */
    private void processResampledAudio(float [] resampled)
    {
        if(mToneAlertGate != null)
        {
            record(resampled);

            try
            {
                if(mNoiseSquelch.isSquelched())
                {
                    boolean callActive = mToneAlertGate.isCallActive();
                    mToneAlertGate.carrierLost();

                    if(callActive)
                    {
                        broadcast(resampled);
                    }
                }
                else
                {
                    float[] audio = mToneAlertGate.process(resampled);

                    if(audio != null)
                    {
                        broadcast(audio);
                    }
                }
            }
            catch(RuntimeException e)
            {
                //Fail open so that a station alert error can't silence the channel
                if(!mToneAlertErrorLogged)
                {
                    mToneAlertErrorLogged = true;
                    mLog.error("Station alert error - playing all channel audio", e);
                }

                if(!mNoiseSquelch.isSquelched())
                {
                    notifyCallContinuation();
                    broadcast(resampled);
                }
            }

            return;
        }

        if(!mNoiseSquelch.isSquelched())
        {
            if(mCTCSSDetector != null)
            {
                CTCSSMessage ctcssMessage = mCTCSSDetector.process(resampled);

                //The detector returns null for a buffer shorter than its minimum block size
                if(ctcssMessage != null)
                {
                    getMessageListener().receive(ctcssMessage);     // sending: one of the listeners is NBFMDecoderState
                    if(ctcssMessage.getCallEvent() != null)
                    {
                        // handles START, CONTINUATION, END.
                        broadcast(new DecoderStateEvent(this, ctcssMessage.getCallEvent(), State.CALL, 0));
                    }
                    mMute = ctcssMessage.getMutedStatus();
                }
            }
            /*
             * While the CTCSS decoder can determine a tone in a single buffer of resampled audio, the DCS decoder
             * requires 2.6 buffers to determine a code. DCSMessage will be null for audio buffers where there is
             * no state change.
             */
            if(mDCSDetector != null)
            {
                DCSMessage dcsMessage = mDCSDetector.process(resampled);
                if (dcsMessage != null)
                {
                    getMessageListener().receive(dcsMessage);     // sending: one of the listeners is NBFMDecoderState
                    if (dcsMessage.getCallEvent() != null)
                    {
                        // handles START, CONTINUATION, END.
                        broadcast(new DecoderStateEvent(this, dcsMessage.getCallEvent(), State.CALL, 0));
                    }
                    mMute = dcsMessage.getMutedStatus();
                }
            }
        }
        else
        {
            // there can still be one buffer's worth of resampled audio after .isSquelched()
            // which may result in two consecutive paths here. While the squelch decoders will mute here,
            // the noise squelch will mute audio downstream in AudioModule (via broadcast(resampled) below).
            if(mCTCSSDetector != null)
            {
                mCTCSSDetector.reset();
                CTCSSMessage message = new CTCSSMessage(mConfiguredCTCSSCodes.getFirst(),
                        "Noise squelch closed.",
                        DecoderStateEvent.Event.END,
                        SquelchCodeState.LOST);
                getMessageListener().receive(message);     // sending: one of the listeners is NBFMDecoderState
                notifyCallEnd();
                mMute = true;
            }
            if(mDCSDetector != null)
            {
                mDCSDetector.inlineReset();
                DCSMessage message = new DCSMessage(mDCSDetector.getmConfiguredCode(),
                        "Noise squelch closed.",
                        DecoderStateEvent.Event.END,
                        SquelchCodeState.LOST);
                getMessageListener().receive(message);       // sending: one of the listeners is NBFMDecoderState
                notifyCallEnd();
                mMute = true;
            }
        }

        if(mSquelchDecoderEnabled && mMute)
        {
            return;     // drop audio buffer here for muting
        }

        broadcast(resampled);
    }

    /**
     * Monitors sample rate change source event(s) to set up the filters, decimation, and demodulator.
     */
    public class SourceEventProcessor implements Listener<SourceEvent>
    {
        @Override
        public void receive(SourceEvent sourceEvent)
        {
            if(sourceEvent.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
            }
        }
    }
}
