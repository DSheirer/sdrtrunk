/*
 * *****************************************************************************
 * Copyright (C) 2014-2025 Dennis Sheirer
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
package io.github.dsheirer.module.decode.am;

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.IDecoderStateEventProvider;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.dsp.am.ISquelchingDemodulator;
import io.github.dsheirer.dsp.am.SquelchingAMDemodulator;
import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.resample.RealResampler;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.AnalogModulation;
import io.github.dsheirer.module.decode.analog.IAnalogSampleListener;
import io.github.dsheirer.module.decode.analog.IAnalogSampleProvider;
import io.github.dsheirer.module.decode.SquelchControlDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.sample.real.IRealBufferProvider;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.ISourceEventProvider;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AM decoder module with integrated squelch control
 */
public class AMDecoder extends SquelchControlDecoder implements ISourceEventListener, ISourceEventProvider,
        IComplexSamplesListener, Listener<ComplexSamples>, IRealBufferProvider,
        IDecoderStateEventProvider, IAnalogSampleProvider
{
    private final static Logger mLog = LoggerFactory.getLogger(AMDecoder.class);
    private static final double DEMODULATED_AUDIO_SAMPLE_RATE = 8000.0;
    private IRealFilter mIBasebandFilter;
    private IRealFilter mQBasebandFilter;
    /**
     * The source has applied the channel filter (getChannelFilter()) and there's no decimation, so the configured
     * channel filter isn't applied.  A null filter still means the decoder isn't configured.
     */
    private boolean mBasebandFilterSkipped;
    private IRealDecimationFilter mIDecimationFilter;
    private IRealDecimationFilter mQDecimationFilter;
    private final ISquelchingDemodulator mDemodulator;
    private RealResampler mResampler;
    private final SourceEventProcessor mSourceEventProcessor = new SourceEventProcessor();
    private Listener<float[]> mResampledBufferListener;
    private Listener<DecoderStateEvent> mDecoderStateEventListener;
    private final double mChannelBandwidth;
    protected boolean mSquelch = true;
    private volatile IAnalogSampleListener mAnalogSampleListener;
    private double mDecimatedSampleRate;

    /**
     * Constructs an instance
     *
     * @param config to setup the AM decoder
     */
    public AMDecoder(DecodeConfigAM config)
    {
        super(config);
        mDemodulator = new SquelchingAMDemodulator(config.getSquelchThreshold(), config.isSquelchAutoTrack(),
                config.getBandwidth().getValue());
		mChannelBandwidth = config.getBandwidth().getValue();
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.AM;
    }

    /**
     * Decimation that this decoder applies to a channel at the sample rate.
     * @param sampleRate of the channel
     * @param channelBandwidth of the decoder
     * @return decimation, or 0 for none
     */
    public static int getDecimation(double sampleRate, double channelBandwidth)
    {
        int decimationRate = 0;

        if(sampleRate / 2 >= (channelBandwidth * 2))
        {
            decimationRate = 2;

            while(sampleRate / decimationRate / 2 >= (channelBandwidth * 2))
            {
                decimationRate *= 2;
            }
        }

        return decimationRate;
    }

    /**
     * Channel filter that this decoder applies ahead of demodulation for the channel bandwidth (see
     * ChannelFilterDesigner), for a source that can apply it instead.  The filter's sample rate is the rate that the
     * decoder decimates the minimum sample rate to, at which the decoder doesn't decimate.
     * @param channelBandwidth of the decoder
     * @param minimumSampleRate of the channel specification
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double channelBandwidth, double minimumSampleRate)
    {
        int decimation = getDecimation(minimumSampleRate, channelBandwidth);
        double sampleRate = decimation > 0 ? minimumSampleRate / decimation : minimumSampleRate;
        return new ChannelSpecification.ChannelFilter(sampleRate, (int)(channelBandwidth * .4),
            (int)(channelBandwidth * .5), rate -> ChannelFilterDesigner.design(rate, channelBandwidth),
            rate -> getDecimation(rate, channelBandwidth) == 0 && rate >= channelBandwidth);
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
    public void reset()
    {
    }

    @Override
    public void start()
    {
    }

    @Override
    public void stop()
    {
    }

    /**
     * Broadcasts the demodulated audio samples to the registered listener.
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
     * @param listener to receive demodulated audio sample buffers.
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
     * Implements the Listener<ComplexSample> interface to receive a stream of complex sample buffers
     */
    @Override
    public void receive(ComplexSamples samples)
    {
        if(mIDecimationFilter == null || mQDecimationFilter == null)
        {
            throw new IllegalStateException("AM demodulator module must receive a sample rate change source " +
                    "event before it can process complex sample buffers");
        }

        float[] decimatedI = mIDecimationFilter.decimateReal(samples.i());
        float[] decimatedQ = mQDecimationFilter.decimateReal(samples.q());

        float[] filteredI = mBasebandFilterSkipped ? decimatedI : mIBasebandFilter.filter(decimatedI);
        float[] filteredQ = mBasebandFilterSkipped ? decimatedQ : mQBasebandFilter.filter(decimatedQ);

        float[] demodulated = mDemodulator.demodulate(filteredI, filteredQ);

        if(mResampler != null)
        {
            //Squelch changed while processing this audio buffer
            if(mDemodulator.isSquelchChanged())
            {
                if(mDemodulator.isMuted())
                {
                    //Demodulator says to mute and we're already muted/squelched = Continue IDLE
                    if(mSquelch)
                    {
                        notifyIdle();
                    }
                    //Demodulator says to mute and we are unmuted = Squelch and End Call
                    else
                    {
                        //Process the final audio and flush the resampler so that audio doesn't carry into the next call
                        mResampler.resample(demodulated, true);
                        mSquelch = true;
                        notifyCallEnd();
                    }
                }
                else
                {
                    //Demodulator says to unmute and we're muted/squelched = Unmute and Start Call
                    if(mSquelch)
                    {
                        mSquelch = false;
                        notifyCallStart();
                    }
                    //Demodulator says to unmute and we're already unmuted = Continue Call
                    else
                    {
                        notifyCallContinuation();
                    }

                    mResampler.resample(demodulated);
                }
            }
            else
            {
                //Demodulator says squelch state didn't change and we're muted/squelched = Continue IDLE
                if(mSquelch)
                {
                    notifyIdle();
                }
                //Demodulator says squelch state didn't change and we're unmuted/unsquelched = Continue CALL
                else
                {
                    notifyCallContinuation();
                    mResampler.resample(demodulated);
                }
            }
        }
        else
        {
            //This shouldn't happen
            notifyIdle();
        }

        //Channel samples for the modulation analysis display, only while it's showing
        IAnalogSampleListener analogSampleListener = mAnalogSampleListener;

        if(analogSampleListener != null)
        {
            analogSampleListener.receive(AnalogModulation.AM, mDecimatedSampleRate, mChannelBandwidth, filteredI,
                    filteredQ, mSquelch);
        }
    }

    @Override
    public void setAnalogSampleListener(IAnalogSampleListener listener)
    {
        mAnalogSampleListener = listener;
    }

    @Override
    public void removeAnalogSampleListener()
    {
        mAnalogSampleListener = null;
    }

    /**
     * Broadcasts a call start state event
     */
    protected void notifyCallStart()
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
     * Registers the listener to receive squelch change events from the demodulator/squelch controller.
     */
    @Override
    public void setSourceEventListener(Listener<SourceEvent> listener)
    {
        mDemodulator.setSourceEventListener(listener);
    }

    /**
     * De-registers the listener
     */
    @Override
    public void removeSourceEventListener()
    {
        mDemodulator.setSourceEventListener(null);
    }

    /**
     * Monitors sample rate change source event(s) to setup the initial I/Q filter and passes squelch threshold
     * change requests down to the demodulator.
     */
    public class SourceEventProcessor implements Listener<SourceEvent>
    {
        @Override
        public void receive(SourceEvent sourceEvent)
        {
            switch(sourceEvent.getEvent())
            {
                //Forward these requests to the sub-class implementation (AM or FM demod) to handle
                case REQUEST_CURRENT_SQUELCH_THRESHOLD:
                case REQUEST_CHANGE_SQUELCH_THRESHOLD:
                case REQUEST_CURRENT_SQUELCH_AUTO_TRACK:
                case REQUEST_CHANGE_SQUELCH_AUTO_TRACK:
                    mDemodulator.receive(sourceEvent);
                    break;
                case NOTIFICATION_SAMPLE_RATE_CHANGE:
                    mBasebandFilterSkipped = false;

                    if(mIBasebandFilter != null)
                    {
                        mIBasebandFilter = null;
                        mQBasebandFilter = null;
                    }

                    double sampleRate = sourceEvent.getValue().doubleValue();
                    int decimationRate = getDecimation(sampleRate, mChannelBandwidth);
                    double decimatedSampleRate = sampleRate;

                    if(decimationRate > 0)
                    {
                        decimatedSampleRate /= decimationRate;
                    }

                    mIDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);
                    mQDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);

                    //The complex sample rate must span the two-sided channel bandwidth.
                    if(decimatedSampleRate < mChannelBandwidth)
                    {
                        throw new IllegalStateException(getDecoderType().name() + " demodulator with channel bandwidth [" +
                                mChannelBandwidth + "] requires a channel sample rate of at least [" + mChannelBandwidth +
                                "] - sample rate of [" + decimatedSampleRate + "] is not supported");
                    }

                    mDemodulator.setSampleRate((int) decimatedSampleRate);
                    mDecimatedSampleRate = decimatedSampleRate;

                    float[] coefficients = ChannelFilterDesigner.design(decimatedSampleRate, mChannelBandwidth);

                    mIBasebandFilter = FilterFactory.getRealFilter(coefficients);
                    mQBasebandFilter = FilterFactory.getRealFilter(coefficients);

                    //Skip the channel filter when the source has applied it (getChannelFilter()) and there's no
                    //decimation
                    mBasebandFilterSkipped = sourceEvent.isChannelFiltered() && decimationRate == 0;

                    mResampler = new RealResampler(decimatedSampleRate, DEMODULATED_AUDIO_SAMPLE_RATE, 4192, 512);
                    mResampler.setListener(resampled -> broadcast(resampled));
                    break;
            }
        }
    }
}
