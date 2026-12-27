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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.decimate.DecimationFilterFactory;
import io.github.dsheirer.dsp.filter.decimate.IRealDecimationFilter;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.real.RealFIRFilter;
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.nio.ByteBuffer;
import java.util.function.LongSupplier;

/**
 * Base EDACS decoder for 9600 or 4800 baud two-level FSK control and working channels.
 *
 * Decimates, filters and FM demodulates the channel, then recovers the symbols from the demodulated samples:
 * <ul>
 *     <li>A filter that integrates over one symbol period, matched to the symbol.</li>
 *     <li>Fractional symbol timing: each symbol is interpolated between the samples either side of the symbol
 *     instant, and a Gardner timing error detector adjusts the symbol instant from the half symbol sample between
 *     each pair of symbols.</li>
 *     <li>Decision directed level tracking: the mean positive and mean negative symbol levels give the center, which
 *     is the carrier offset, and the amplitude that each symbol is normalized to.</li>
 * </ul>
 *
 * The subclass receives each symbol as a soft value, nominally +1 for a positive and -1 for a negative frequency
 * deviation, through processSymbol().
 *
 * As a FeedbackDecoder, this decoder reports the measured carrier offset when a subclass indicates a valid message,
 * for automatic tuner PPM correction, and sends the symbols to the symbol view.  As an IByteBufferProvider it provides
 * the symbols for demodulated bit stream recording.
 */
public abstract class AbstractEDACSDecoder extends FeedbackDecoder implements IByteBufferProvider,
    IComplexSamplesListener, ISourceEventListener, Listener<ComplexSamples>
{
    /**
     * Sample rate before any sample rate is set, so that demodulated samples can be processed directly.
     */
    private static final double DEFAULT_SAMPLE_RATE = 48000.0;

    /**
     * The channel is decimated to the lowest rate at or above this, 5 or more samples per symbol at 9600 baud
     * and 10 or more at 4800.
     */
    private static final double MINIMUM_DECIMATED_RATE = 48000.0;

    private static final int CHANNEL_FILTER_ATTENUATION = 60;
    private static final double CHANNEL_FILTER_SAMPLE_RATE = 50000.0; //Hertz
    private static final int BYTE_BUFFER_SIZE = 512;

    /**
     * Gardner timing loop gain, as a fraction of a symbol period per unit of timing error.  Gains of 0.02 to 0.1
     * decode within 1% of the same number of messages from a control channel recording.  Without timing tracking,
     * the symbol clock difference between the transmitter and the tuner costs 28% of the messages.
     */
    private static final double TIMING_GAIN = 0.05;
    private static final float TIMING_ERROR_LIMIT = 1.0f;

    /**
     * Gain of the decision directed symbol level tracking, per symbol.
     */
    private static final float LEVEL_GAIN = 0.02f;

    /**
     * Symbols of the same polarity in a row after which the level of the other polarity is moved toward the level of
     * this polarity.  Data does not have runs this long, but a carrier offset larger than the symbol levels
     * would otherwise leave every symbol on one side of the center and the center would never follow it.
     */
    private static final int MAXIMUM_RUN_LENGTH = 64;

    /**
     * The symbol view shows a 4-level constellation at +/- PI/4 and +/- 3PI/4.  The two FSK levels are sent to it as
     * the outer symbols.
     */
    private static final float SYMBOL_VIEW_DEVIATION = (float)(Math.PI * 3.0 / 4.0);
    private static final float SYMBOL_VIEW_MAXIMUM = (float)Math.PI;

    /**
     * Length of the sample history for interpolating the symbol and the half symbol samples.  A power of 2.
     */
    private static final int HISTORY_LENGTH = 64;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;

    private final SignalRate mSignalRate;
    private final IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private final BinaryToByteBufferAssembler mByteBufferAssembler = new BinaryToByteBufferAssembler(BYTE_BUFFER_SIZE);
    private LongSupplier mTimestampSupplier = System::currentTimeMillis;
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mChannelFilterI;
    private IRealFilter mChannelFilterQ;
    /**
     * The source has applied the channel filter (getChannelFilter(SignalRate)) and there's no decimation, so the configured
     * channel filter isn't applied.  It's cleared at the start of each sample rate change, so a rate that the channel
     * filter design rejects leaves the decoder applying its previous channel filter, or failing on a null one, as
     * before.
     */
    private boolean mChannelFilterSkipped;
    private IRealFilter mSymbolFilter;
    private double mSamplesPerSymbol;
    private float mNominalLevel;
    private final float[] mHistory = new float[HISTORY_LENGTH];
    private long mSampleIndex;
    private double mSymbolInstant;
    private float mPreviousSymbol;
    private float mPositiveLevel;
    private float mNegativeLevel;
    private int mRunLength;
    private boolean mRunPositive;

    /**
     * Constructs an instance that processes demodulated samples at 48 kHz until a sample rate is set.
     * @param signalRate of the channel
     */
    protected AbstractEDACSDecoder(SignalRate signalRate)
    {
        mSignalRate = signalRate;
        configureSymbolRecovery(DEFAULT_SAMPLE_RATE);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.EDACS;
    }

    /**
     * Processes a symbol.
     * @param symbol soft value, nominally +1 for a positive and -1 for a negative frequency deviation
     */
    protected abstract void processSymbol(float symbol);

    /**
     * Resets the symbol processing, for example when the sample rate of the source changes.
     */
    protected abstract void resetSymbolProcessing();

    /**
     * Channel filter that this decoder applies ahead of demodulation, for a source that can apply it instead.  At the
     * filter's sample rate the decoder doesn't decimate.  The symbol filter after the FM demodulator is always applied.
     * @param signalRate of the channel
     */
    public static ChannelSpecification.ChannelFilter getChannelFilter(SignalRate signalRate)
    {
        return new ChannelSpecification.ChannelFilter(CHANNEL_FILTER_SAMPLE_RATE, signalRate.getFilterPass(),
            signalRate.getFilterStop(), sampleRate -> getChannelFilterTaps(signalRate, sampleRate),
            sampleRate -> isUndecimated(signalRate, sampleRate));
    }

    /**
     * Designs the channel filter ahead of the FM demodulator.  Noise beyond the signal costs messages on weak signals.
     */
    private static float[] getChannelFilterTaps(SignalRate signalRate, double sampleRate)
    {
        return FilterFactory.getLowPass(sampleRate, signalRate.getFilterPass(), signalRate.getFilterStop(),
            CHANNEL_FILTER_ATTENUATION, WindowType.HAMMING, true);
    }

    /**
     * Indicates if setSampleRate() accepts the sample rate and doesn't decimate it.  Below twice the channel filter's
     * stop frequency, the channel filter design rejects the rate.
     */
    private static boolean isUndecimated(SignalRate signalRate, double sampleRate)
    {
        return sampleRate >= 2 * signalRate.getFilterStop() && sampleRate < 2 * MINIMUM_DECIMATED_RATE;
    }

    /**
     * Sets the sample rate of the complex samples.
     * @param sampleRate in Hertz
     */
    public void setSampleRate(double sampleRate)
    {
        setSampleRate(sampleRate, false);
    }

    /**
     * Sets the sample rate of the complex samples.
     * @param sampleRate in Hertz
     * @param channelFiltered true if the source has already applied this decoder's channel filter
     * (getChannelFilter(SignalRate)) at this sample rate, so that the channel filter is skipped when there's no decimation.  The
     * symbol filter is always applied.
     */
    public void setSampleRate(double sampleRate, boolean channelFiltered)
    {
        mChannelFilterSkipped = false;

        int decimation = 1;

        while((sampleRate / decimation) >= (2 * MINIMUM_DECIMATED_RATE))
        {
            decimation *= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        double decimatedSampleRate = sampleRate / decimation;

        float[] taps = getChannelFilterTaps(mSignalRate, decimatedSampleRate);
        mChannelFilterI = FilterFactory.getRealFilter(taps);
        mChannelFilterQ = FilterFactory.getRealFilter(taps);

        //Skip the channel filter when the source has applied it (getChannelFilter(SignalRate)) and there's no decimation
        mChannelFilterSkipped = channelFiltered && decimation == 1;

        configureSymbolRecovery(decimatedSampleRate);
        resetSymbolProcessing();
    }

    /**
     * Configures the symbol filter and timing for the sample rate of the demodulated samples.
     * @param sampleRate of the demodulated samples
     */
    private void configureSymbolRecovery(double sampleRate)
    {
        //The demodulated sample values are radians per sample at this rate
        setDecimatedSampleRate(sampleRate);
        mSamplesPerSymbol = sampleRate / mSignalRate.getSymbolRate();
        mSymbolFilter = new RealFIRFilter(FilterFactory.getIntegrateAndDump(sampleRate,
            mSignalRate.getSymbolRate()));
        mNominalLevel = (float)(2.0 * Math.PI * mSignalRate.getNominalDeviation() / sampleRate);
        mSampleIndex = -1;
        mSymbolInstant = mSamplesPerSymbol;
        mPreviousSymbol = 0;
        resetLevels();
    }

    /**
     * Discards the measured symbol levels and carrier offset, which no longer apply when the frequency of the source
     * changes.
     */
    private void resetLevels()
    {
        mPositiveLevel = mNominalLevel;
        mNegativeLevel = -mNominalLevel;
        mRunLength = 0;
    }

    /**
     * Sets the source of message timestamps, for example the playback position of a recording.  Defaults to the
     * current time.
     */
    public void setTimestampSupplier(LongSupplier timestampSupplier)
    {
        mTimestampSupplier = timestampSupplier;
    }

    /**
     * Timestamp for a message that is decoded now.
     */
    protected long getTimestamp()
    {
        return mTimestampSupplier.getAsLong();
    }

    /**
     * Processes a bit of the demodulated bit stream that this decoder provides, for example from a recording of it.
     * @param bit where a one is a negative frequency deviation
     */
    public void processBit(boolean bit)
    {
        processSymbol(bit ? -1f : 1f);
    }

    /**
     * Broadcasts any partially filled demodulated bitstream buffer, for example at the end of a recording.
     */
    public void flushBitstream()
    {
        mByteBufferAssembler.flush();
    }

    @Override
    public void receive(ComplexSamples samples)
    {
        if(mDecimationFilterI == null)
        {
            return;
        }

        float[] i = mDecimationFilterI.decimateReal(samples.i());
        float[] q = mDecimationFilterQ.decimateReal(samples.q());

        if(!mChannelFilterSkipped)
        {
            i = mChannelFilterI.filter(i);
            q = mChannelFilterQ.filter(q);
        }

        process(mDemodulator.demodulate(i, q));
    }

    /**
     * Processes demodulated samples at the decimated sample rate, or at 48 kHz when no sample rate is set.  This
     * method is public so that the decoder can be tested with demodulated samples.
     * @param samples to process
     */
    public void process(float[] samples)
    {
        float[] filtered = mSymbolFilter.filter(samples);

        for(float sample : filtered)
        {
            mSampleIndex++;
            mHistory[(int)(mSampleIndex & HISTORY_MASK)] = sample;

            //Linear interpolation between the samples either side of the symbol instant needs the sample after it
            while(mSymbolInstant <= mSampleIndex - 1)
            {
                symbol();
            }
        }
    }

    /**
     * Recovers the symbol at the current symbol instant and advances the symbol instant by one symbol period, plus
     * the timing correction.
     */
    private void symbol()
    {
        float sample = interpolate(mSymbolInstant);
        float halfSymbolSample = interpolate(mSymbolInstant - mSamplesPerSymbol / 2.0);
        float center = getCenter();
        float amplitude = Math.max((mPositiveLevel - mNegativeLevel) / 2.0f, mNominalLevel * 0.01f);
        float symbol = (sample - center) / amplitude;
        float halfSymbol = (halfSymbolSample - center) / amplitude;
        boolean positive = symbol >= 0;

        updateLevels(sample, positive);

        //Gardner timing error: the half symbol sample between two symbols of opposite polarity is zero when the
        //symbols are sampled at the symbol center.  A positive error means the symbols are sampled late.
        float error = Math.clamp(halfSymbol * (mPreviousSymbol - symbol) / 2.0f, -TIMING_ERROR_LIMIT,
            TIMING_ERROR_LIMIT);
        mPreviousSymbol = symbol;
        mSymbolInstant += mSamplesPerSymbol * (1.0 + TIMING_GAIN * error);

        //A negative frequency deviation is a one bit in the demodulated bit stream
        mByteBufferAssembler.process(!positive);
        broadcast(Math.clamp(symbol * SYMBOL_VIEW_DEVIATION, -SYMBOL_VIEW_MAXIMUM, SYMBOL_VIEW_MAXIMUM));
        processSymbol(symbol);
    }

    /**
     * Updates the level of the symbol's polarity with the symbol sample.
     * @param sample value of the symbol
     * @param positive polarity of the symbol
     */
    private void updateLevels(float sample, boolean positive)
    {
        if(positive)
        {
            mPositiveLevel += (sample - mPositiveLevel) * LEVEL_GAIN;
        }
        else
        {
            mNegativeLevel += (sample - mNegativeLevel) * LEVEL_GAIN;
        }

        if(positive == mRunPositive)
        {
            mRunLength++;
        }
        else
        {
            mRunPositive = positive;
            mRunLength = 1;
        }

        if(mRunLength > MAXIMUM_RUN_LENGTH)
        {
            if(positive)
            {
                mNegativeLevel += (sample - mNegativeLevel) * LEVEL_GAIN;
            }
            else
            {
                mPositiveLevel += (sample - mPositiveLevel) * LEVEL_GAIN;
            }
        }
    }

    /**
     * Interpolates the filtered demodulated sample at a fractional sample index.
     * @param index of the sample, no later than the sample before the most recent sample
     * @return interpolated sample
     */
    private float interpolate(double index)
    {
        long integral = (long)Math.floor(index);
        float mu = (float)(index - integral);
        float first = mHistory[(int)(integral & HISTORY_MASK)];
        float second = mHistory[(int)((integral + 1) & HISTORY_MASK)];
        return first + (second - first) * mu;
    }

    /**
     * Center between the positive and negative symbol levels, which is the carrier offset in radians per sample.
     */
    private float getCenter()
    {
        return (mPositiveLevel + mNegativeLevel) / 2.0f;
    }

    /**
     * Indicates that a valid message was decoded, so that the symbol levels are of a signal.  Reports the carrier
     * offset, as the phase locked loop error of other decoders is, for automatic tuner PPM correction.
     */
    protected void messageDecoded()
    {
        //The correction that removes the offset has the opposite sign to the offset
        processPLLError(-getCenter());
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

    private void process(SourceEvent sourceEvent)
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
                resetLevels();
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue(), sourceEvent.isChannelFiltered());
                break;
            default:
                break;
        }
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
}
