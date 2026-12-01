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

package io.github.dsheirer.module.decode.moto;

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
 * Motorola Type II (SmartNet/SmartZone) control channel decoder for the 3600 baud FSK control channel.
 *
 * Decimates, filters and FM demodulates the channel, then resamples the demodulated samples to 18 kHz, or 5 samples
 * per symbol, for the symbol processor to slice into symbols.
 *
 * As a FeedbackDecoder, this decoder measures the carrier offset from the symbols of each valid word and reports it
 * for automatic tuner PPM correction, and sends the symbols to the symbol view.  As an IByteBufferProvider it provides
 * the symbols for demodulated bit stream recording.
 */
public class MotorolaTypeIIDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    protected static final int SAMPLES_PER_SYMBOL = 5;
    private static final double SYMBOL_RATE = 3600.0;
    private static final double RESAMPLED_RATE = SYMBOL_RATE * SAMPLES_PER_SYMBOL;
    private static final double MAXIMUM_DECIMATED_RATE = 96000.0;
    private static final int CHANNEL_FILTER_PASS = 12500;
    private static final int CHANNEL_FILTER_STOP = 14000;
    private static final int CHANNEL_FILTER_ATTENUATION = 60;

    /**
     * Highest stop frequency of the channel filter, as a fraction of the decimated sample rate.
     */
    private static final double CHANNEL_FILTER_MAXIMUM_STOP = 0.48;
    private static final int BYTE_BUFFER_SIZE = 512;

    /**
     * Settled symbols of each polarity that a carrier offset measurement requires.
     */
    private static final int MINIMUM_SYMBOL_COUNT = 8;

    /**
     * Symbols collected without a valid word before the collected symbols are discarded as noise.  This is longer
     * than a word (84 symbols).
     */
    private static final int MAXIMUM_SYMBOL_COUNT = 256;
    private static final float MEASUREMENT_GAIN = 0.1f;
    private static final float DEVIATION_GAIN = 0.01f;

    /**
     * The symbol view shows a 4-level constellation at +/- PI/4 and +/- 3PI/4.  The two FSK levels are sent to it as
     * the outer symbols.
     */
    private static final float SYMBOL_VIEW_DEVIATION = (float)(Math.PI * 3.0 / 4.0);
    private static final float SYMBOL_VIEW_MAXIMUM = (float)Math.PI;

    private final IDemodulator mDemodulator = FmDemodulatorFactory.getFmDemodulator();
    private final BinaryToByteBufferAssembler mByteBufferAssembler = new BinaryToByteBufferAssembler(BYTE_BUFFER_SIZE);
    private final MotorolaTypeIISymbolProcessor mSymbolProcessor;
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

    /**
     * Constructs an instance
     * @param config with the band plan of the system
     */
    public MotorolaTypeIIDecoder(DecodeConfigMotorolaTypeII config)
    {
        mSymbolProcessor = new MotorolaTypeIISymbolProcessor(this, getMessageListener(), new Bandplan(config));
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.MOTOROLA_TYPE_II;
    }

    @Override
    public String getProtocolDescription()
    {
        return "Motorola Type II";
    }

    /**
     * Sets the sample rate of the complex samples.
     * @param sampleRate in Hertz
     */
    public void setSampleRate(double sampleRate)
    {
        int decimation = 1;

        while((sampleRate / decimation) >= MAXIMUM_DECIMATED_RATE)
        {
            decimation *= 2;
        }

        mDecimationFilterI = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimationFilterQ = DecimationFilterFactory.getRealDecimationFilter(decimation);
        mDecimatedSampleRate = sampleRate / decimation;

        //The demodulated sample values are radians per sample at the decimated rate.  Resampling does not change them.
        setDecimatedSampleRate(mDecimatedSampleRate);

        //The channel filter fits a decimated sample rate of 30 kHz or more.  A lower rate gets a narrower filter.
        int stop = Math.min(CHANNEL_FILTER_STOP, (int)(mDecimatedSampleRate * CHANNEL_FILTER_MAXIMUM_STOP));
        int pass = stop - (CHANNEL_FILTER_STOP - CHANNEL_FILTER_PASS);
        float[] taps = FilterFactory.getLowPass(mDecimatedSampleRate, pass, stop, CHANNEL_FILTER_ATTENUATION,
            WindowType.HAMMING, true);
        mBasebandFilterI = FilterFactory.getRealFilter(taps);
        mBasebandFilterQ = FilterFactory.getRealFilter(taps);
        mResamplePointer = 0;
        mResampleStarted = false;
        resetCarrierOffsetMeasurement();
        mSymbolProcessor.reset();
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
        mSymbolProcessor.process(resample(mDemodulator.demodulate(i, q)));
    }

    /**
     * Resamples the demodulated samples from the decimated sample rate to 18 kHz by linear interpolation.
     * @param samples at the decimated sample rate
     * @return samples at 18 kHz
     */
    private float[] resample(float[] samples)
    {
        double step = RESAMPLED_RATE / mDecimatedSampleRate;
        int capacity = (int)(samples.length * step) + 2;

        if(mResampleBuffer.length < capacity)
        {
            mResampleBuffer = new float[capacity];
        }

        int count = 0;

        for(float sample : samples)
        {
            mResamplePointer += step;

            while(mResamplePointer >= 1.0)
            {
                mResamplePointer -= 1.0;

                if(mResampleStarted && count < mResampleBuffer.length)
                {
                    //The output sample lies this fraction of an input sample before the current input sample
                    float back = (float)(mResamplePointer / step);
                    mResampleBuffer[count++] = sample + (mResamplePrevious - sample) * back;
                }
                else
                {
                    mResampleStarted = true;
                }
            }

            mResamplePrevious = sample;
        }

        return Arrays.copyOf(mResampleBuffer, count);
    }

    /**
     * Processes a symbol from the sample phase that is producing words: adds it to the demodulated bit stream, to the
     * carrier offset measurement and sends it to the symbol view.
     *
     * The carrier offset is measured from settled symbols only: a symbol with the same polarity as the symbols either
     * side of it.  The level of a symbol next to a transition depends on its neighbors, and the bias that adds to the
     * measurement changes with the message content.
     * @param positive true if the symbol is a positive frequency deviation, which is a one bit
     * @param sample demodulated sample value of the symbol
     */
    protected void symbol(boolean positive, float sample)
    {
        mByteBufferAssembler.process(positive);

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
     * Indicates that a valid word was decoded from the symbols processed since the previous word.  The carrier offset
     * is the midpoint between the mean positive and mean negative settled symbol, which does not depend on the mix of
     * ones and zeros in the word.  It is reported, as the phase locked loop error of other decoders is, for automatic
     * tuner PPM correction.
     */
    protected void wordDecoded()
    {
        if(mPositiveCount >= MINIMUM_SYMBOL_COUNT && mNegativeCount >= MINIMUM_SYMBOL_COUNT)
        {
            float center = (mPositiveSum / mPositiveCount + mNegativeSum / mNegativeCount) / 2.0f;

            //The first measurement is used as is and later measurements are averaged in, to reduce the noise of a
            //measurement from one word.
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
                mSymbolProcessor.frequencyChanged();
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
