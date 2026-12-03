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
import io.github.dsheirer.dsp.fm.FmDemodulatorFactory;
import io.github.dsheirer.dsp.fm.IDemodulator;
import io.github.dsheirer.dsp.symbol.BinaryToByteBufferAssembler;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Base EDACS decoder for 9600 baud GFSK control and working channels.
 *
 * Decimates, filters and FM demodulates the channel, then resamples the demodulated samples to 48 kHz, or 5 samples
 * per symbol, for the subclass to slice into symbols.
 *
 * As a FeedbackDecoder, this decoder measures the carrier offset from the symbols of each valid message and reports it
 * for automatic tuner PPM correction, and sends the symbols to the symbol view.  As an IByteBufferProvider it provides
 * the symbols for demodulated bit stream recording.
 */
public abstract class AbstractEDACSDecoder extends FeedbackDecoder implements IByteBufferProvider,
    IComplexSamplesListener, ISourceEventListener, Listener<ComplexSamples>
{
    protected static final int SAMPLES_PER_SYMBOL = 5;
    private static final double SYMBOL_RATE = 9600.0;
    private static final double RESAMPLED_RATE = SYMBOL_RATE * SAMPLES_PER_SYMBOL;

    /**
     * Channel filter ahead of the FM demodulator.  98% of the signal power is within 6 kHz of the carrier and noise
     * beyond that costs messages on weak signals.  The number of voice frames decoded from recordings falls sharply
     * with a pass frequency below 5 kHz.
     */
    private static final int CHANNEL_FILTER_PASS = 6000;
    private static final int CHANNEL_FILTER_STOP = 8000;
    private static final int CHANNEL_FILTER_ATTENUATION = 60;
    private static final int BYTE_BUFFER_SIZE = 512;

    /**
     * Settled symbols of each polarity that a carrier offset measurement requires.
     */
    private static final int MINIMUM_SYMBOL_COUNT = 8;

    /**
     * Symbols collected without a valid message before the collected symbols are discarded as noise.  This is longer
     * than a control channel frame (288 symbols) and a ProVoice frame (768 symbols).
     */
    private static final int MAXIMUM_SYMBOL_COUNT = 1024;
    private static final float MEASUREMENT_GAIN = 0.1f;
    private static final float DEVIATION_GAIN = 0.01f;

    /**
     * The carrier offset tracker follows the mean of the demodulated samples.  It is slow against the symbol rate so
     * that it does not follow the data.
     */
    private static final double OFFSET_TRACKER_GAIN = 0.001;
    private static final double OFFSET_MAXIMUM = 2.0;

    /**
     * The symbol view shows a 4-level constellation at +/- PI/4 and +/- 3PI/4.  The two GFSK levels are sent to it as
     * the outer symbols.
     */
    private static final float SYMBOL_VIEW_DEVIATION = (float)(Math.PI * 3.0 / 4.0);
    private static final float SYMBOL_VIEW_MAXIMUM = (float)Math.PI;

    private final IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private final BinaryToByteBufferAssembler mByteBufferAssembler = new BinaryToByteBufferAssembler(BYTE_BUFFER_SIZE);
    private IRealDecimationFilter mDecimationFilterI;
    private IRealDecimationFilter mDecimationFilterQ;
    private IRealFilter mBasebandFilterI;
    private IRealFilter mBasebandFilterQ;
    private double mDecimatedSampleRate;
    private float[] mResampleBuffer = new float[0];
    private double mResamplePointer;
    private float mResamplePrevious;
    private boolean mResampleStarted;
    private float mPositiveSum;
    private float mNegativeSum;
    private int mPositiveCount;
    private int mNegativeCount;
    private int mSymbolCount;
    private boolean mPreviousPositive;
    private boolean mPreviousPositive2;
    private float mPreviousSample;
    private float mSymbolCenter;
    private float mSymbolDeviation;
    private boolean mSymbolCenterMeasured;

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.EDACS;
    }

    /**
     * Processes demodulated samples at 48 kHz, or 5 samples per symbol.  This method is public so that the decoder
     * can be tested with demodulated sample recordings.
     * @param samples to process
     */
    public abstract void process(float[] samples);

    /**
     * Resets the symbol processing, for example when the sample rate of the source changes.
     */
    protected abstract void resetSymbolProcessing();

    /**
     * Sets the sample rate of the complex samples.
     * @param sampleRate in Hertz
     */
    public void setSampleRate(double sampleRate)
    {
        int decimation = 1;

        while((sampleRate / decimation) >= (2 * RESAMPLED_RATE))
        {
            decimation *= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimatedSampleRate = sampleRate / decimation;

        //The demodulated sample values are radians per sample at the decimated rate.  Resampling does not change them.
        setDecimatedSampleRate(mDecimatedSampleRate);

        float[] taps = FilterFactory.getLowPass(mDecimatedSampleRate, CHANNEL_FILTER_PASS, CHANNEL_FILTER_STOP,
            CHANNEL_FILTER_ATTENUATION, WindowType.HAMMING, true);
        mBasebandFilterI = FilterFactory.getRealFilter(taps);
        mBasebandFilterQ = FilterFactory.getRealFilter(taps);
        mResamplePointer = 0;
        mResampleStarted = false;
        resetCarrierOffsetMeasurement();
        resetSymbolProcessing();
    }

    /**
     * Updates a tracked carrier offset with a demodulated sample.  The symbol slicers subtract the tracked offset
     * from each sample.
     * @param offset tracked so far
     * @param sample demodulated sample
     * @return updated offset
     */
    protected static double trackCarrierOffset(double offset, float sample)
    {
        return Math.clamp(offset * (1.0 - OFFSET_TRACKER_GAIN) + sample * OFFSET_TRACKER_GAIN, -OFFSET_MAXIMUM,
            OFFSET_MAXIMUM);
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
        i = mBasebandFilterI.filter(i);
        q = mBasebandFilterQ.filter(q);
        process(resample(mDemodulator.demodulate(i, q)));
    }

    /**
     * Resamples the demodulated samples from the decimated sample rate to 48 kHz by linear interpolation.
     * @param samples at the decimated sample rate
     * @return samples at 48 kHz
     */
    private float[] resample(float[] samples)
    {
        if(samples.length == 0)
        {
            return samples;
        }

        if(!mResampleStarted)
        {
            mResamplePrevious = samples[0];
            mResamplePointer = 1.0;
            mResampleStarted = true;
        }

        double step = mDecimatedSampleRate / RESAMPLED_RATE;
        int capacity = (int)(samples.length / step) + 2;

        if(mResampleBuffer.length < capacity)
        {
            mResampleBuffer = new float[capacity];
        }

        int count = 0;

        while(mResamplePointer < samples.length)
        {
            int index = (int)mResamplePointer;
            float previous = index == 0 ? mResamplePrevious : samples[index - 1];
            mResampleBuffer[count++] = (float)(previous + (samples[index] - previous) * (mResamplePointer - index));
            mResamplePointer += step;
        }

        mResamplePointer -= samples.length;
        mResamplePrevious = samples[samples.length - 1];
        return Arrays.copyOf(mResampleBuffer, count);
    }

    /**
     * Processes a symbol from the sample phase that is producing messages: adds it to the demodulated bit stream,
     * to the carrier offset measurement and sends it to the symbol view.
     *
     * The carrier offset is measured from settled symbols only: a symbol with the same polarity as the symbols either
     * side of it.  The level of a symbol next to a transition depends on its neighbors, and the bias that adds to the
     * measurement changes with the message content.
     * @param bit value of the symbol
     * @param positive true if the symbol is a positive frequency deviation
     * @param sample demodulated sample value of the symbol
     */
    protected void symbol(boolean bit, boolean positive, float sample)
    {
        mByteBufferAssembler.process(bit);

        if(++mSymbolCount > MAXIMUM_SYMBOL_COUNT)
        {
            resetSymbolMeasurement();
        }

        if(mSymbolCount > 2 && positive == mPreviousPositive && positive == mPreviousPositive2)
        {
            if(positive)
            {
                mPositiveSum += mPreviousSample;
                mPositiveCount++;
            }
            else
            {
                mNegativeSum += mPreviousSample;
                mNegativeCount++;
            }
        }

        mPreviousPositive2 = mPreviousPositive;
        mPreviousPositive = positive;
        mPreviousSample = sample;

        //Scale the symbol to the symbol view from the mean deviation of the symbols
        float deviation = sample - mSymbolCenter;
        mSymbolDeviation += (Math.abs(deviation) - mSymbolDeviation) * DEVIATION_GAIN;

        if(mSymbolDeviation > 0)
        {
            broadcast(Math.clamp(deviation / mSymbolDeviation * SYMBOL_VIEW_DEVIATION, -SYMBOL_VIEW_MAXIMUM,
                SYMBOL_VIEW_MAXIMUM));
        }
    }

    /**
     * Indicates that a valid message was decoded from the symbols processed since the previous message.  The carrier
     * offset is the midpoint between the mean positive and mean negative settled symbol, which does not depend on
     * the mix of ones and zeros in the message.  It is reported, as the phase locked loop error of other decoders is,
     * for automatic tuner PPM correction.
     */
    protected void messageDecoded()
    {
        if(mPositiveCount >= MINIMUM_SYMBOL_COUNT && mNegativeCount >= MINIMUM_SYMBOL_COUNT)
        {
            float center = (mPositiveSum / mPositiveCount + mNegativeSum / mNegativeCount) / 2.0f;

            //The first measurement is used as is and later measurements are averaged in, to reduce the noise of a
            //measurement from one message.
            mSymbolCenter = mSymbolCenterMeasured ? mSymbolCenter + (center - mSymbolCenter) * MEASUREMENT_GAIN : center;
            mSymbolCenterMeasured = true;

            //The correction that removes the offset has the opposite sign to the offset
            processPLLError(-mSymbolCenter);
        }

        resetSymbolMeasurement();
    }

    /**
     * Discards the symbols collected for the next carrier offset measurement.
     */
    private void resetSymbolMeasurement()
    {
        mPositiveSum = 0;
        mNegativeSum = 0;
        mPositiveCount = 0;
        mNegativeCount = 0;
        mSymbolCount = 0;
    }

    /**
     * Discards the measured carrier offset, which no longer applies when the sample rate or the frequency of the
     * source changes.
     */
    private void resetCarrierOffsetMeasurement()
    {
        resetSymbolMeasurement();
        mSymbolCenter = 0;
        mSymbolDeviation = 0;
        mSymbolCenterMeasured = false;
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
                resetCarrierOffsetMeasurement();
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue());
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
