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
 * Decimates, filters and FM demodulates the channel.  An automatic frequency control loop removes the carrier offset
 * ahead of the channel filter, so that the filter can be narrow: the FM demodulator has a threshold below which noise
 * clicks swamp the signal, and the less noise the filter passes, the weaker the signal at the threshold.  The
 * demodulated samples are averaged over a symbol period, which is the matched filter for the symbols and removes the
 * noise above the symbol rate, then resampled to 36 kHz, or 10 samples per symbol, for the symbol processor.
 *
 * As a FeedbackDecoder, this decoder measures the carrier offset from the symbols of each valid word and reports it
 * for automatic tuner PPM correction, and sends the symbols to the symbol view.  As an IByteBufferProvider it provides
 * the symbols for demodulated bit stream recording.
 */
public class MotorolaTypeIIDecoder extends FeedbackDecoder implements IByteBufferProvider, IComplexSamplesListener,
    ISourceEventListener, Listener<ComplexSamples>
{
    protected static final int SAMPLES_PER_SYMBOL = 10;
    private static final double SYMBOL_RATE = 3600.0;
    private static final double RESAMPLED_RATE = SYMBOL_RATE * SAMPLES_PER_SYMBOL;
    private static final double MAXIMUM_DECIMATED_RATE = 96000.0;
    private static final int CHANNEL_FILTER_PASS = 5000;
    private static final int CHANNEL_FILTER_STOP = 6500;
    private static final int CHANNEL_FILTER_ATTENUATION = 60;

    /**
     * Highest stop frequency of the channel filter, as a fraction of the decimated sample rate.
     */
    private static final double CHANNEL_FILTER_MAXIMUM_STOP = 0.48;
    private static final int BYTE_BUFFER_SIZE = 512;

    /**
     * Time constant of the automatic frequency control loop while no words are decoded, in seconds.  The loop
     * follows the mean of the demodulated samples, so it must be slow against the words.  The mean also follows the
     * mix of ones and zeros in the words, so once words are decoded the loop follows the carrier offset that is
     * measured from the symbols instead.
     */
    private static final double AFC_TIME_CONSTANT = 0.2;

    /**
     * Fraction of the carrier offset measured from a word that the automatic frequency control removes
     */
    private static final double AFC_WORD_GAIN = 0.2;

    /**
     * Largest carrier offset that the automatic frequency control removes, in Hertz.  It limits how far the loop
     * wanders on noise.
     */
    private static final double AFC_MAXIMUM_OFFSET = 7000.0;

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
    private double mAfcGain;
    private double mAfcMaximum;
    private double mAfcFrequency;
    private boolean mAfcWordsDecoded;
    private double mAfcI = 1.0;
    private double mAfcQ;
    private float[] mMixedI = new float[0];
    private float[] mMixedQ = new float[0];
    private float[] mMatchedFilter = new float[1];
    private int mMatchedFilterPointer;
    private float mMatchedFilterSum;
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

        //The channel filter fits a decimated sample rate of 30 kHz or more.  A lower rate gets a narrower filter.  It
        //follows the automatic frequency control mix, so it always applies: a source can't apply it instead (see
        //DecodeConfigMotorolaTypeII.getChannelSpecification()) and SourceEvent.isChannelFiltered() is ignored.
        int stop = Math.min(CHANNEL_FILTER_STOP, (int)(mDecimatedSampleRate * CHANNEL_FILTER_MAXIMUM_STOP));
        int pass = stop - (CHANNEL_FILTER_STOP - CHANNEL_FILTER_PASS);
        float[] taps = FilterFactory.getLowPass(mDecimatedSampleRate, pass, stop, CHANNEL_FILTER_ATTENUATION,
            WindowType.HAMMING, true);
        mBasebandFilterI = FilterFactory.getRealFilter(taps);
        mBasebandFilterQ = FilterFactory.getRealFilter(taps);
        mAfcGain = 1.0 / (AFC_TIME_CONSTANT * mDecimatedSampleRate);
        mAfcMaximum = 2.0 * Math.PI * AFC_MAXIMUM_OFFSET / mDecimatedSampleRate;
        mAfcFrequency = 0;
        mAfcWordsDecoded = false;
        mAfcI = 1.0;
        mAfcQ = 0;
        mMatchedFilter = new float[Math.max(1, (int)Math.round(mDecimatedSampleRate / SYMBOL_RATE))];
        mMatchedFilterPointer = 0;
        mMatchedFilterSum = 0;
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
        mix(i, q);
        i = mBasebandFilterI.filter(mMixedI);
        q = mBasebandFilterQ.filter(mMixedQ);
        float[] demodulated = mDemodulator.demodulate(i, q);
        updateAfc(demodulated);
        mSymbolProcessor.process(resample(demodulated));
    }

    /**
     * Mixes the samples with the automatic frequency control oscillator, which removes the carrier offset, into the
     * mixed sample buffers.  The input samples can belong to the source, so they are not changed.
     * @param i samples
     * @param q samples
     */
    private void mix(float[] i, float[] q)
    {
        if(mMixedI.length != i.length)
        {
            mMixedI = new float[i.length];
            mMixedQ = new float[i.length];
        }

        double stepI = Math.cos(-mAfcFrequency);
        double stepQ = Math.sin(-mAfcFrequency);

        for(int x = 0; x < i.length; x++)
        {
            mMixedI[x] = (float)(i[x] * mAfcI - q[x] * mAfcQ);
            mMixedQ[x] = (float)(i[x] * mAfcQ + q[x] * mAfcI);
            double rotatedI = mAfcI * stepI - mAfcQ * stepQ;
            mAfcQ = mAfcI * stepQ + mAfcQ * stepI;
            mAfcI = rotatedI;
        }

        //Normalize the oscillator so that rounding errors don't change its amplitude
        double magnitude = Math.sqrt(mAfcI * mAfcI + mAfcQ * mAfcQ);
        mAfcI /= magnitude;
        mAfcQ /= magnitude;
    }

    /**
     * Updates the automatic frequency control from the demodulated samples, which are the residual carrier offset
     * plus the data, in radians per sample, while no words are decoded.
     * @param demodulated samples
     */
    private void updateAfc(float[] demodulated)
    {
        if(mAfcWordsDecoded)
        {
            return;
        }

        double sum = 0;

        for(float sample : demodulated)
        {
            sum += sample;
        }

        mAfcFrequency = Math.clamp(mAfcFrequency + mAfcGain * sum, -mAfcMaximum, mAfcMaximum);
    }

    /**
     * Averages the demodulated samples over a symbol period and resamples them from the decimated sample rate to
     * 36 kHz by linear interpolation.  The average also removes the noise that the resampling would otherwise fold
     * into the symbols.
     * @param samples at the decimated sample rate
     * @return samples at 36 kHz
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

        for(float demodulated : samples)
        {
            mMatchedFilterSum += demodulated - mMatchedFilter[mMatchedFilterPointer];
            mMatchedFilter[mMatchedFilterPointer] = demodulated;

            if(++mMatchedFilterPointer >= mMatchedFilter.length)
            {
                mMatchedFilterPointer = 0;

                //Sum the filter again to stop rounding error building up in the running sum
                float sum = 0;

                for(float value : mMatchedFilter)
                {
                    sum += value;
                }

                mMatchedFilterSum = sum;
            }

            float sample = mMatchedFilterSum / mMatchedFilter.length;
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
            mAfcWordsDecoded = false;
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
     * that remains after the automatic frequency control is the midpoint between the mean positive and mean negative
     * settled symbol, which does not depend on the mix of ones and zeros in the word.  The automatic frequency control
     * removes part of it from the next samples, and the carrier offset that it then removes is reported, as the phase
     * locked loop error of other decoders is, for automatic tuner PPM correction.
     */
    protected void wordDecoded()
    {
        if(mPositiveCount >= MINIMUM_SYMBOL_COUNT && mNegativeCount >= MINIMUM_SYMBOL_COUNT)
        {
            float center = (mPositiveSum / mPositiveCount + mNegativeSum / mNegativeCount) / 2.0f;
            mAfcFrequency = Math.clamp(mAfcFrequency + AFC_WORD_GAIN * center, -mAfcMaximum, mAfcMaximum);
            mAfcWordsDecoded = true;

            //The symbol view is centered on the offset that remains.  The first measurement is used as is and later
            //measurements are averaged in, to reduce the noise of a measurement from one word.
            mSymbolCenter = mSymbolCenterMeasured ? mSymbolCenter + (center - mSymbolCenter) * MEASUREMENT_GAIN : center;
            mSymbolCenterMeasured = true;

            //The correction that removes the offset has the opposite sign to the offset
            processPLLError((float)-mAfcFrequency);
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
        mAfcWordsDecoded = false;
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
