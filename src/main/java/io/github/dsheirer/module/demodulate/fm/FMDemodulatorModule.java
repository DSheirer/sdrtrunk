/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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
package io.github.dsheirer.module.demodulate.fm;

import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.resample.RealResampler;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.dsp.squelch.PowerMonitor;
import io.github.dsheirer.module.Module;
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
 * FM Demodulator with integrated fractional resampler.
 *
 * Note: no filtering is applied to the demodulated audio.
 */
public class FMDemodulatorModule extends Module implements ISourceEventListener, ISourceEventProvider,
        IComplexSamplesListener, Listener<ComplexSamples>, IRealBufferProvider
{
    private final static Logger mLog = LoggerFactory.getLogger(FMDemodulatorModule.class);
    private static final double DEMODULATED_AUDIO_SAMPLE_RATE = 8000.0;
    /**
     * Channel bandwidth of the FM demodulator for the LTR, LTR-Net, MPT1327 and Passport decoders.
     */
    public static final double DEFAULT_CHANNEL_BANDWIDTH = 12500.0;
    private IRealFilter mIBasebandFilter;
    private IRealFilter mQBasebandFilter;
    /**
     * The source has applied the channel filter (getChannelFilter()) and there's no decimation, so the configured
     * channel filter isn't applied.  A null filter still means the demodulator isn't configured.
     */
    private boolean mBasebandFilterSkipped;
    private IRealDecimationFilter mIDecimationFilter;
    private IRealDecimationFilter mQDecimationFilter;
    private IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private PowerMonitor mPowerMonitor = new PowerMonitor();
    private RealResampler mResampler;
    private SourceEventProcessor mSourceEventProcessor = new SourceEventProcessor();
    private Listener<float[]> mResampledBufferListener;
    private double mChannelBandwidth;

    /**
     * Creates an FM demodulator for the specified channel bandwidth and output sample rate.
     *
     * A baseband I/Q filter will be constructed to low pass filter the incoming sample buffer stream to the desired
     * channel bandwidth and the demodulated output will be resampled to the desired output sample rate.  The input
     * low pass filter is constructed at runtime based on receiving a sample rate notification source event.
     */
    public FMDemodulatorModule(double channelBandwidth)
    {
        mChannelBandwidth = channelBandwidth;
    }

    /**
     * Channel filter that this demodulator applies ahead of demodulation, for a source that can apply it instead.  The
     * filter's sample rate is twice the channel bandwidth, the lowest that the demodulator supports, where it doesn't
     * decimate.  Its pass and stop frequencies are 40% and 50% of the channel bandwidth (see designChannelFilter()).
     * @param channelBandwidth of the demodulator
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(double channelBandwidth)
    {
        return new ChannelSpecification.ChannelFilter(channelBandwidth * 2.0, (int)(channelBandwidth * .4),
            (int)(channelBandwidth * .5), sampleRate -> designChannelFilter(sampleRate, channelBandwidth),
            sampleRate -> isUndecimated(sampleRate, channelBandwidth));
    }

    /**
     * Indicates if the demodulator accepts the sample rate and doesn't decimate it, for the channel bandwidth.
     */
    private static boolean isUndecimated(double sampleRate, double channelBandwidth)
    {
        return sampleRate / 2 < channelBandwidth * 2 && sampleRate >= 2.0 * channelBandwidth;
    }

    /**
     * Designs the channel filter for the (decimated) sample rate: pass and stop edges at 40% and 50% of the channel
     * bandwidth (5000 and 6250 Hz for 12.5 kHz) at the sample rate that the filter is applied at, the same design as
     * the NBFM decoder's (ChannelFilterDesigner).  That's the response the filter had when it was designed at twice the
     * sample rate with edges at 80% and 100% of the bandwidth, and the designer checks the remez design's response and
     * falls back to a windowed sinc filter, sized to meet the response, at a rate where the remez design doesn't
     * converge (for 12.5 kHz, rates near 25.5 and 40.3 kHz and some above about 43 kHz).
     * @param sampleRate of the channel at the demodulator
     * @param channelBandwidth of the demodulator
     * @return taps
     */
    public static float[] designChannelFilter(double sampleRate, double channelBandwidth)
    {
        return ChannelFilterDesigner.design(sampleRate, channelBandwidth);
    }

    /**
     * Broadcasts the demodulated audio samples to the registered listener.
     * @param demodulatedSamples to broadcast
     */
    /**
     * Decimation rate that the demodulator applies to the channel sample rate: a power of 2 that keeps the decimated
     * rate at least twice the channel bandwidth, or 0 for no decimation.
     * @param sampleRate of the channel
     * @param channelBandwidth of the demodulator
     * @return decimation rate, or 0
     */
    public static int getDecimationRate(double sampleRate, double channelBandwidth)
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
     * Sample rate at which the demodulator measures the phase change between samples.  The demodulated audio values
     * are radians per sample at this rate, and resampling the audio to 8 kHz doesn't change them: a carrier offset of
     * F Hertz is a DC offset of 2 * PI * F / rate in the audio.
     * @param sampleRate of the channel
     * @param channelBandwidth of the demodulator
     * @return demodulation sample rate
     */
    public static double getDemodulatedSampleRate(double sampleRate, double channelBandwidth)
    {
        int decimationRate = getDecimationRate(sampleRate, channelBandwidth);
        return decimationRate > 0 ? sampleRate / decimationRate : sampleRate;
    }

    protected void broadcast(float[] demodulatedSamples)
    {
        if(mResampledBufferListener != null)
        {
            mResampledBufferListener.receive(demodulatedSamples);
        }
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return mSourceEventProcessor;
    }

    @Override
    public void dispose()
    {
        mDemodulator = null;
    }

    @Override
    public void reset() {}
    @Override
    public void start() {}
    @Override
    public void stop() {}

    @Override
    public void setBufferListener(Listener<float[]> listener)
    {
        mResampledBufferListener = listener;
    }

    @Override
    public void removeBufferListener()
    {
        mResampledBufferListener = null;
    }

    @Override
    public void receive(ComplexSamples samples)
    {
        if(mIBasebandFilter == null || mIDecimationFilter == null)
        {
            throw new IllegalStateException("FM demodulator module must receive a sample rate change source " +
                    "event before it can process complex sample buffers");
        }

        float[] decimatedI = mIDecimationFilter.decimateReal(samples.i());
        float[] decimatedQ = mQDecimationFilter.decimateReal(samples.q());
        float[] filteredI = mBasebandFilterSkipped ? decimatedI : mIBasebandFilter.filter(decimatedI);
        float[] filteredQ = mBasebandFilterSkipped ? decimatedQ : mQBasebandFilter.filter(decimatedQ);
        float[] demodulated = mDemodulator.demodulate(filteredI, filteredQ);
        mPowerMonitor.process(filteredI, filteredQ);

        if(mResampler != null)
        {
            mResampler.resample(demodulated);
        }
    }

    @Override
    public void setSourceEventListener(Listener<SourceEvent> listener)
    {
        mPowerMonitor.setSourceEventListener(listener);
    }

    @Override
    public void removeSourceEventListener()
    {
        mPowerMonitor.setSourceEventListener(null);
    }

    /**
     * Monitors sample rate change source event(s) to setup the initial I/Q filter
     */
    public class SourceEventProcessor implements Listener<SourceEvent>
    {
        @Override
        public void receive(SourceEvent sourceEvent)
        {
            if(sourceEvent.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                mBasebandFilterSkipped = false;
                double sampleRate = sourceEvent.getValue().doubleValue();

                int decimationRate = getDecimationRate(sampleRate, mChannelBandwidth);
                double decimatedSampleRate = getDemodulatedSampleRate(sampleRate, mChannelBandwidth);

                mIDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);
                mQDecimationFilter = DecimationFilterFactory.getRealDecimationFilter(decimationRate);

                if((decimatedSampleRate < (2.0 * mChannelBandwidth)))
                {
                    throw new IllegalStateException("FM demodulator with channel bandwidth [" +
                            mChannelBandwidth + "] requires a channel sample rate of [" + (2.0 * mChannelBandwidth +
                            "] - sample rate of [" + decimatedSampleRate + "] is not supported"));
                }

                float[] coefficients = designChannelFilter(decimatedSampleRate, mChannelBandwidth);

                mIBasebandFilter = FilterFactory.getRealFilter(coefficients);
                mQBasebandFilter = FilterFactory.getRealFilter(coefficients);

                //Skip the channel filter when the source has applied it (getChannelFilter()) and there's no decimation
                mBasebandFilterSkipped = sourceEvent.isChannelFiltered() && decimationRate == 0;

                mResampler = new RealResampler(decimatedSampleRate, DEMODULATED_AUDIO_SAMPLE_RATE, 4192, 512);
                mResampler.setListener(resampled -> broadcast(resampled));
            }
        }
    }
}
