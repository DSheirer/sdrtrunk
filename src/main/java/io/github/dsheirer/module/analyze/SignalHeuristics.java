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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.dsp.fft.ComplexFFT;
import io.github.dsheirer.dsp.fft.ComplexFFTFactory;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.window.WindowFactory;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.module.analyze.HeuristicResult.Heuristic;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Measures characteristics of the centered signal that don't depend on a protocol decoder: whether it's bauded and at
 * what rate, whether it's FSK or PSK, whether it carries modulated voice, or whether it's an unmodulated carrier.
 *
 * The signal is low-pass filtered to its occupied bandwidth, or to the channel passband when no signal stands out from
 * the floor, and processed in blocks of about 80 ms.  Only blocks whose power is within 6 dB of the strongest recent
 * block are measured, so that an intermittent signal isn't measured while it's off the air.  The envelope is gated in
 * 2.5 ms pieces, so that the gaps between TDMA bursts aren't measured as envelope variation.
 *
 * <ul>
 * <li>Envelope: the squared coefficient of variation of the magnitude, less the variation that noise adds at the
 * measured SNR.  FM and FSK signals have a constant envelope, while linear PSK and AM signals don't.</li>
 * <li>Baud rate: symbol transitions put a spectral line at the symbol rate in the squared magnitude (linear PSK) and
 * in the magnitude of the FM discriminator's derivative (FSK).  The bin that stands highest above the median of the
 * spectrum around it (a narrow line, not a slope) gives the rate, which is snapped to a common rate when it's
 * close.  An audio tone also makes a line, so a line that the linear discriminator shows more strongly (a tone, or
 * the second harmonic of one), or a rate beyond 1.5 times the occupied bandwidth, isn't a symbol rate.  Symbols put
 * more of their line in the nonlinear measures than in the linear discriminator.</li>
 * <li>Symbols: once the baud rate is known, {@link SymbolStatistics} samples the symbols at each timing phase.  The
 * differential phase across one symbol tells the PSK order (2, 4 or 8), and the histogram of the FM discriminator at
 * the best phase has a peak at each FSK level.</li>
 * <li>FSK: clear levels, or a constant envelope, on a bauded signal.  MSK and GMSK have DQPSK's phase changes, and
 * GMSK's levels aren't clear, but the pair of lines in the 2nd power with a constant envelope makes them FSK.</li>
 * <li>PSK: phase coherence at a PSK order, on a signal whose envelope isn't constant or whose levels aren't clear.
 * C4FM has the same phase changes as pi/4 DQPSK but holds clear levels at a constant envelope.  Or a single spectral
 * line in the 2nd, 4th or 8th power of the signal ({@link PowerLineDetector}), which gives the PSK order and the
 * carrier offset to a fraction of a Hertz.</li>
 * <li>Voice: the audio energy of speech rises and falls with syllables, unlike the steady energy of data, tones or
 * noise.  The spread of 20 ms frame energies (dB) over each second measures it, from the FM audio and from the
 * envelope (AM), and the larger of the two is the voice measure.</li>
 * <li>Inverted voice: FM voice whose audio spectrum centroid is high, because an inversion scrambler mirrors the
 * speech spectrum.</li>
 * <li>Wideband or noise-like: the envelope kurtosis against a constant envelope in noise at the measured SNR, which
 * is Gaussian for OFDM and spread spectrum signals, or the {@link WidebandSurvey} of the tuner spectrum.</li>
 * <li>Fingerprint: the baud rate, modulation, levels and deviation against the {@link ProtocolFingerprint} table.</li>
 * <li>Transmission: the {@link BurstTracker} on-air share and TDMA bursts, the simulcast or multipath distortion of
 * the symbols, and the carrier's frequency error against the channel raster.</li>
 * </ul>
 */
public class SignalHeuristics
{
    private static final DecimalFormat RATE_FORMAT = new DecimalFormat("0");
    private static final DecimalFormat DB_FORMAT = new DecimalFormat("0");
    private static final DecimalFormat KHZ_FORMAT = new DecimalFormat("0.0");
    private static final DecimalFormat OFFSET_FORMAT = new DecimalFormat("+0;-0");
    private static final DecimalFormat PPM_FORMAT = new DecimalFormat("+0.00;-0.00");
    private static final DecimalFormat MHZ_FORMAT = new DecimalFormat("0.00000");
    /**
     * Least differential phase coherence of a PSK signal
     */
    private static final double PSK_COHERENCE = 0.35;
    /**
     * Expected false power lines in each search of a power's spectrum: about 1% of analyses of a signal without lines
     * show one, across the eight searches (single lines and pairs of four powers)
     */
    private static final double EXPECTED_FALSE_LINES = 0.001;
    /**
     * Power line strengths (dB) from a marginal line to decisive PSK evidence
     */
    private static final double POWER_LINE_LOW_DB = 4.0;
    private static final double POWER_LINE_HIGH_DB = 8.0;
    /**
     * Clarity of the symbol levels from which they're clearly FSK levels
     */
    private static final double FSK_LEVEL_CLARITY = 0.6;
    /**
     * Audio spectral centroids (Hz) from normal to inverted voice
     */
    private static final double INVERTED_CENTROID_LOW = 1900.0;
    private static final double INVERTED_CENTROID_HIGH = 2400.0;
    /**
     * Spectrum shape variation (dB) from a steady signal to simulcast or multipath
     */
    private static final double SHAPE_VARIATION_LOW = 1.5;
    private static final double SHAPE_VARIATION_HIGH = 3.0;
    /**
     * Most normalized kurtosis of a noise-like signal: beyond it, the envelope varies more than Gaussian noise, e.g. a
     * fading or keyed signal
     */
    private static final double GAUSSIAN_MAX = 1.3;
    /**
     * Common symbol rates that a measured rate within 2% is snapped to
     */
    private static final double[] COMMON_RATES = {1200, 2400, 3600, 4800, 6000, 9600, 18000};
    private static final double LOWEST_RATE = 1000.0;
    /**
     * Half width in bins of the neighborhood that a spectral line is measured against, and of the line itself
     */
    private static final int LINE_NEIGHBORHOOD = 24;
    private static final int LINE_WIDTH = 2;
    /**
     * Least strength (6 dB) of a line in the linear discriminator that can mark a tone
     */
    private static final double TONE_LINE_RATIO = 4.0;
    /**
     * Length of the pieces that the envelope is gated in, in seconds
     */
    private static final double ENVELOPE_PIECE_SECONDS = 0.0025;
    /**
     * Blocks needed before the baud rate is estimated
     */
    private static final int MIN_BAUD_BLOCKS = 6;
    /**
     * Ratio of a gated block's power to the strongest recent block's power (-6 dB)
     */
    private static final double GATE_RATIO = 0.25;
    /**
     * Decay per block of the strongest recent block power
     */
    private static final double PEAK_DECAY = 0.995;
    /**
     * Share of the discriminator's audio band energy in its two strongest lines above which a block is FM tones
     */
    private static final double TONE_PURITY = 0.8;
    /**
     * Half width in Hertz of a tone's line in the discriminator spectrum
     */
    private static final double TONE_LINE_HZ = 50.0;
    private static final double AUDIO_SAMPLE_RATE = 8000.0;
    private static final int AUDIO_FRAME = 160;
    private static final int VOICE_WINDOW_FRAMES = 50;
    private static final int AUDIO_FFT_SIZE = 256;
    /**
     * Segments of a block in the spectrum shape measurement, and the share of the occupied bandwidth measured
     */
    private static final int RIPPLE_SEGMENTS = 8;
    private static final double RIPPLE_BANDWIDTH_SHARE = 0.6;
    /**
     * Most block shapes kept: 30 seconds at 80 ms blocks is 375
     */
    private static final int MAX_RIPPLE_SHAPES = 4000;

    private final double mSampleRate;
    private final double mBandwidth;
    private final double mSnr;
    private final boolean mSignalFound;
    private final int mEnvelopePiece;
    private final int mBlockSize;
    private final float[] mTaps;
    private final float[] mHistoryI;
    private final float[] mHistoryQ;
    private int mHistoryPointer;
    private final float[] mBlockI;
    private final float[] mBlockQ;
    private int mBlockPointer;
    private final ComplexFFT mFFT;
    private final float[] mWindow;
    private final float[] mFFTI;
    private final float[] mFFTQ;
    private final double[] mEnvelopeSpectrum;
    private final double[] mDiscriminatorSpectrum;
    private final double[] mLinearSpectrum;
    private double mToneRate;
    private final double mHistogramRange;
    private double mPeakBlockPower;
    private int mGatedBlocks;
    private volatile double mCarrierOffset = Double.NaN;
    private boolean mGated;
    //Medians of the pieces, so that the pieces that straddle the edge of a burst don't count
    private final MedianHistogram mEnvelopeVariations = new MedianHistogram(0.0, 2.0, 4000);
    private double mBaudRate;
    private double mBaudStrength;
    private double mCoherenceSum;
    private int mCoherenceBlocks;

    //Symbol statistics, bursts and activity
    private final SymbolStatistics mSymbols;
    private final BurstTracker mBursts;

    //Spectral lines of the signal raised to powers: PSK order and carrier offset.  Filtered wider than the signal by
    //the carrier offset that's searched, so that a signal that isn't well centered keeps both of its edges.
    private final PowerLineDetector mPowerLines;
    private final float[] mLineTaps;
    private final float[] mLineBlockI;
    private final float[] mLineBlockQ;

    //Envelope kurtosis E|x|^4 / (E|x|^2)^2 of the on pieces: 1 for a constant envelope, 2 for a Gaussian signal
    private final MedianHistogram mKurtosis = new MedianHistogram(1.0, 5.0, 4000);

    //Residual carrier offset: mean of the discriminator
    private double mFrequencySum;
    private long mFrequencyCount;

    //In-band spectrum shape of each block, for the variation of the shape over time
    private final int mRippleSize;
    private final int mRippleLowBin;
    private final int mRippleHighBin;
    private final ComplexFFT mRippleFFT;
    private final float[] mRippleWindow;
    private final List<float[]> mRippleShapes = new ArrayList<>();
    private BurstTracker.Activity mActivity;
    private double mActivitySeconds;

    //Audio spectrum of the FM audio, weighted by frame energy, for the spectral centroid of the voice
    private final ComplexFFT mAudioFFT = ComplexFFTFactory.getComplexFFT(AUDIO_FFT_SIZE);
    private final float[] mAudioWindow = WindowFactory.getWindow(WindowType.HANN, AUDIO_FFT_SIZE);
    private final float[] mAudioBuffer = new float[AUDIO_FFT_SIZE];
    private int mAudioBufferPointer;
    private final double[] mAudioSpectrum = new double[AUDIO_FFT_SIZE / 2];

    //Voice from FM audio
    private final Biquad mAudioHighPass = Biquad.highPass(AUDIO_SAMPLE_RATE, 300.0);
    private double mAudioFrameEnergy;
    private int mAudioFrameCount;
    private final double[] mFMVoiceFrames = new double[VOICE_WINDOW_FRAMES];
    private int mFMVoiceFrameCount;
    private double mFMVoiceSpreadSum;
    private int mFMVoiceWindows;

    //Voice from the AM envelope
    private final int mEnvelopeFrame;
    private double mEnvelopeFrameSum;
    private double mEnvelopeFrameSquares;
    private int mEnvelopeFrameCount;
    private final double[] mAMVoiceFrames = new double[VOICE_WINDOW_FRAMES];
    private int mAMVoiceFrameCount;
    private double mAMVoiceSpreadSum;
    private int mAMVoiceWindows;

    /**
     * Constructs an instance
     * @param sampleRate of the centered samples
     * @param measurement of the signal from the centerer
     */
    public SignalHeuristics(double sampleRate, SignalCenterer.Measurement measurement)
    {
        mSampleRate = sampleRate;
        mSignalFound = measurement.signalFound();
        mBandwidth = mSignalFound ? measurement.bandwidth() :
            (measurement.passband() > 0 ? measurement.passband() : 12500.0);
        mSnr = mSignalFound ? measurement.snr() : Double.NaN;
        mEnvelopePiece = Math.max(16, (int)Math.round(sampleRate * ENVELOPE_PIECE_SECONDS));

        int blockSize = 512;

        //About 80 ms, e.g. 4096 samples at 50 kHz, for 12 Hz spectral line resolution
        while(blockSize * 2 <= sampleRate * 0.1)
        {
            blockSize *= 2;
        }

        mBlockSize = blockSize;
        mBlockI = new float[blockSize];
        mBlockQ = new float[blockSize];
        mFFT = ComplexFFTFactory.getComplexFFT(blockSize);
        mWindow = WindowFactory.getWindow(WindowType.HANN, blockSize);
        mFFTI = new float[blockSize];
        mFFTQ = new float[blockSize];
        mEnvelopeSpectrum = new double[blockSize / 2];
        mDiscriminatorSpectrum = new double[blockSize / 2];
        mLinearSpectrum = new double[blockSize / 2];
        mHistogramRange = Math.max(1000.0, mBandwidth / 2.0);
        mEnvelopeFrame = (int)Math.round(sampleRate * 0.02);

        //Low-pass filter to the occupied bandwidth, with a margin
        //At least 3 kHz, so that the filter doesn't turn a narrow FM signal's deviation into envelope variation
        double cutoff = Math.min(sampleRate * 0.45, Math.max(3000.0, mBandwidth / 2.0 * 1.15 + 300.0));
        mTaps = FilterFactory.getLowPass(sampleRate, (long)cutoff, 63, WindowType.BLACKMAN);
        mHistoryI = new float[mTaps.length];
        mHistoryQ = new float[mTaps.length];

        mSymbols = new SymbolStatistics(sampleRate, mHistogramRange * 1.5);
        mBursts = new BurstTracker(sampleRate, mSnr);
        mPowerLines = new PowerLineDetector(sampleRate, blockSize, EXPECTED_FALSE_LINES);
        //The channel's DC, where the analyzer's shift to center the signal put it
        mPowerLines.setExcluded(-measurement.centerOffset());
        double lineCutoff = mSignalFound ? Math.min(sampleRate * 0.45, cutoff + PowerLineDetector.MAX_OFFSET_HZ) :
            sampleRate * 0.45;
        mLineTaps = FilterFactory.getLowPass(sampleRate, (long)lineCutoff, mTaps.length, WindowType.BLACKMAN);
        mLineBlockI = new float[blockSize];
        mLineBlockQ = new float[blockSize];

        mRippleSize = blockSize / RIPPLE_SEGMENTS;
        mRippleFFT = ComplexFFTFactory.getComplexFFT(mRippleSize);
        mRippleWindow = WindowFactory.getWindow(WindowType.HANN, mRippleSize);
        double rippleBinHz = sampleRate / mRippleSize;
        int rippleHalf = mSignalFound ? (int)Math.floor(mBandwidth * RIPPLE_BANDWIDTH_SHARE / 2.0 / rippleBinHz) : 0;
        mRippleLowBin = -rippleHalf;
        mRippleHighBin = rippleHalf;
    }

    /**
     * Processes centered complex samples
     */
    public void receive(ComplexSamples samples)
    {
        float[] i = samples.i();
        float[] q = samples.q();
        int taps = mTaps.length;

        for(int x = 0; x < i.length; x++)
        {
            mHistoryI[mHistoryPointer] = i[x];
            mHistoryQ[mHistoryPointer] = q[x];
            float accumulatorI = 0.0f;
            float accumulatorQ = 0.0f;
            float lineI = 0.0f;
            float lineQ = 0.0f;
            int index = mHistoryPointer;

            for(int tap = 0; tap < taps; tap++)
            {
                accumulatorI += mTaps[tap] * mHistoryI[index];
                accumulatorQ += mTaps[tap] * mHistoryQ[index];
                lineI += mLineTaps[tap] * mHistoryI[index];
                lineQ += mLineTaps[tap] * mHistoryQ[index];

                if(--index < 0)
                {
                    index = taps - 1;
                }
            }

            mHistoryPointer = (mHistoryPointer + 1) % taps;
            mBlockI[mBlockPointer] = accumulatorI;
            mBlockQ[mBlockPointer] = accumulatorQ;
            mLineBlockI[mBlockPointer] = lineI;
            mLineBlockQ[mBlockPointer] = lineQ;
            mBlockPointer++;

            if(mBlockPointer == mBlockSize)
            {
                mBlockPointer = 0;
                processBlock();
            }
        }
    }

    private void processBlock()
    {
        int size = mBlockSize;
        double power = 0.0;

        for(int x = 0; x < size; x++)
        {
            power += mBlockI[x] * mBlockI[x] + mBlockQ[x] * mBlockQ[x];
        }

        power /= size;
        mBursts.process(mBlockI, mBlockQ, size);
        mPeakBlockPower = Math.max(power, mPeakBlockPower * PEAK_DECAY);
        mGated = power > 0 && power >= mPeakBlockPower * GATE_RATIO;

        processEnvelopeVoice();

        if(!mGated)
        {
            return;
        }

        mGatedBlocks++;

        //Envelope variation, from the pieces of the block where the signal is on
        float[] magnitude = new float[size];

        for(int x = 0; x < size; x++)
        {
            magnitude[x] = (float)Math.sqrt(mBlockI[x] * mBlockI[x] + mBlockQ[x] * mBlockQ[x]);
        }

        for(int start = 0; start + mEnvelopePiece <= size; start += mEnvelopePiece)
        {
            double sum = 0.0;
            double squares = 0.0;

            for(int x = start; x < start + mEnvelopePiece; x++)
            {
                sum += magnitude[x];
                squares += magnitude[x] * magnitude[x];
            }

            if(squares / mEnvelopePiece >= mPeakBlockPower * GATE_RATIO && sum > 0)
            {
                //Each piece against its own level, so that level changes between pieces (fades, or TDMA bursts
                //from radios at different levels) aren't envelope variation
                double mean = sum / mEnvelopePiece;
                double meanPower = squares / mEnvelopePiece;
                mEnvelopeVariations.add((meanPower - mean * mean) / (mean * mean));

                double powerSquares = 0.0;

                for(int x = start; x < start + mEnvelopePiece; x++)
                {
                    double piecePower = magnitude[x] * magnitude[x];
                    powerSquares += piecePower * piecePower;
                }

                mKurtosis.add((powerSquares / mEnvelopePiece) / (meanPower * meanPower));
            }
        }

        //FM discriminator in Hertz
        double hertzPerRadian = mSampleRate / (2.0 * Math.PI);
        float[] frequency = new float[size];

        for(int x = 1; x < size; x++)
        {
            double re = mBlockI[x] * mBlockI[x - 1] + mBlockQ[x] * mBlockQ[x - 1];
            double im = mBlockQ[x] * mBlockI[x - 1] - mBlockI[x] * mBlockQ[x - 1];
            frequency[x] = (float)(Math.atan2(im, re) * hertzPerRadian);
        }

        frequency[0] = frequency[1];

        for(float hertz: frequency)
        {
            mFrequencySum += hertz;
        }

        mFrequencyCount += size;
        //Spectrum of the linear discriminator, where an audio tone shows as a line and symbols don't
        double frequencyMean = 0.0;

        for(int x = 0; x < size; x++)
        {
            frequencyMean += frequency[x];
        }

        frequencyMean /= size;

        for(int x = 0; x < size; x++)
        {
            mFFTI[x] = (float)((frequency[x] - frequencyMean) * mWindow[x]);
            mFFTQ[x] = 0.0f;
        }

        mFFT.forward(mFFTI, mFFTQ);

        for(int x = 0; x < mLinearSpectrum.length; x++)
        {
            mLinearSpectrum[x] += (double)mFFTI[x] * mFFTI[x] + (double)mFFTQ[x] * mFFTQ[x];
        }

        //FM tones (paging, selective calling, DTMF) are deterministic, so they make spectral lines and phase coherence
        //like symbols do.  Blocks that are one or two pure tones aren't measured as symbols.
        if(getTonePurity(mFFTI, mFFTQ) >= TONE_PURITY)
        {
            return;
        }

        measureShape();
        mPowerLines.process(mLineBlockI, mLineBlockQ);

        //Spectral line of the squared magnitude, normalized to the block power
        for(int x = 0; x < size; x++)
        {
            mFFTI[x] = (float)((magnitude[x] * magnitude[x] / power - 1.0) * mWindow[x]);
            mFFTQ[x] = 0.0f;
        }

        accumulateSpectrum(mEnvelopeSpectrum);



        double derivativeMean = 0.0;

        for(int x = 1; x < size; x++)
        {
            derivativeMean += Math.abs(frequency[x] - frequency[x - 1]);
        }

        derivativeMean /= (size - 1);

        for(int x = 0; x < size; x++)
        {
            double derivative = x > 0 ? Math.abs(frequency[x] - frequency[x - 1]) : derivativeMean;
            mFFTI[x] = (float)((derivativeMean > 0 ? derivative / derivativeMean - 1.0 : 0.0) * mWindow[x]);
            mFFTQ[x] = 0.0f;
        }

        accumulateSpectrum(mDiscriminatorSpectrum);

        if(mGatedBlocks >= MIN_BAUD_BLOCKS)
        {
            estimateBaudRate();
        }

        mSymbols.setBaudRate(mBaudRate);
        mSymbols.process(mBlockI, mBlockQ, frequency, mPeakBlockPower * GATE_RATIO);

        //Differential phase coherence across one symbol
        if(mBaudRate > 0)
        {
            int lag = (int)Math.round(mSampleRate / mBaudRate);

            if(lag >= 1 && lag < size / 2)
            {
                double re4 = 0.0;
                double im4 = 0.0;
                int count = 0;

                for(int x = lag; x < size; x++)
                {
                    double re = mBlockI[x] * mBlockI[x - lag] + mBlockQ[x] * mBlockQ[x - lag];
                    double im = mBlockQ[x] * mBlockI[x - lag] - mBlockI[x] * mBlockQ[x - lag];
                    double angle = 4.0 * Math.atan2(im, re);
                    re4 += Math.cos(angle);
                    im4 += Math.sin(angle);
                    count++;
                }

                mCoherenceSum += Math.sqrt(re4 * re4 + im4 * im4) / count;
                mCoherenceBlocks++;
            }
        }
    }

    /**
     * Keeps the shape of the block's in-band spectrum: an average of the spectra of its segments, in dB relative to
     * their mean.  Multipath and simulcast delays make frequency selective fades that change the shape over time.
     */
    private void measureShape()
    {
        int bins = mRippleHighBin - mRippleLowBin + 1;

        if(bins < 5 || mRippleShapes.size() >= MAX_RIPPLE_SHAPES)
        {
            return;
        }

        double[] spectrum = new double[mRippleSize];
        float[] i = new float[mRippleSize];
        float[] q = new float[mRippleSize];

        for(int segment = 0; segment < RIPPLE_SEGMENTS; segment++)
        {
            int offset = segment * mRippleSize;

            for(int x = 0; x < mRippleSize; x++)
            {
                i[x] = mBlockI[offset + x] * mRippleWindow[x];
                q[x] = mBlockQ[offset + x] * mRippleWindow[x];
            }

            mRippleFFT.forward(i, q);

            for(int x = 0; x < mRippleSize; x++)
            {
                spectrum[x] += (double)i[x] * i[x] + (double)q[x] * q[x];
            }
        }

        float[] shape = new float[bins];
        double mean = 0.0;

        for(int bin = mRippleLowBin; bin <= mRippleHighBin; bin++)
        {
            double value = spectrum[(bin + mRippleSize) % mRippleSize];
            shape[bin - mRippleLowBin] = (float)(10.0 * Math.log10(Math.max(value, 1E-30)));
            mean += shape[bin - mRippleLowBin];
        }

        mean /= bins;

        for(int x = 0; x < bins; x++)
        {
            shape[x] -= (float)mean;
        }

        mRippleShapes.add(shape);
    }

    /**
     * Variation of the in-band spectrum shape over time in dB, beyond the variation of the shape measurement itself,
     * or NaN when there are too few blocks.  The shape of a steady signal stays put, while the fades of multipath and
     * simulcast move.
     */
    private double getShapeVariation()
    {
        int blocks = mRippleShapes.size();

        if(blocks < 10)
        {
            return Double.NaN;
        }

        int bins = mRippleShapes.get(0).length;
        double[] average = new double[bins];

        for(float[] shape: mRippleShapes)
        {
            for(int x = 0; x < bins; x++)
            {
                average[x] += shape[x];
            }
        }

        for(int x = 0; x < bins; x++)
        {
            average[x] /= blocks;
        }

        double squares = 0.0;

        for(float[] shape: mRippleShapes)
        {
            for(int x = 0; x < bins; x++)
            {
                double difference = shape[x] - average[x];
                squares += difference * difference;
            }
        }

        double variation = Math.sqrt(squares / (blocks * bins));

        //A segment average spectrum in dB varies by about 5.6 / sqrt(segments) dB with a noise-like signal
        double measurement = 5.6 / Math.sqrt(RIPPLE_SEGMENTS);
        return Math.sqrt(Math.max(0.0, variation * variation - measurement * measurement));
    }

    /**
     * Adds the power spectrum of the FFT input arrays to the accumulator, for the positive frequencies
     */
    /**
     * Share of the FM discriminator's audio band (200 to 3400 Hz) energy in its two strongest lines, from the
     * transformed block
     */
    private double getTonePurity(float[] i, float[] q)
    {
        double binHz = mSampleRate / mBlockSize;
        int low = (int)Math.ceil(200.0 / binHz);
        int high = Math.min(mBlockSize / 2 - 1, (int)Math.floor(3400.0 / binHz));
        int width = Math.max(2, (int)Math.round(TONE_LINE_HZ / binHz));
        double total = 0.0;
        double[] power = new double[high + 1];

        for(int x = low; x <= high; x++)
        {
            power[x] = (double)i[x] * i[x] + (double)q[x] * q[x];
            total += power[x];
        }

        if(total <= 0)
        {
            return 0.0;
        }

        double lines = 0.0;

        for(int line = 0; line < 2; line++)
        {
            int peak = low;

            for(int x = low; x <= high; x++)
            {
                if(power[x] > power[peak])
                {
                    peak = x;
                }
            }

            for(int x = Math.max(low, peak - width); x <= Math.min(high, peak + width); x++)
            {
                lines += power[x];
                power[x] = 0.0;
            }
        }

        return lines / total;
    }

    private void accumulateSpectrum(double[] accumulator)
    {
        mFFT.forward(mFFTI, mFFTQ);

        for(int x = 0; x < accumulator.length; x++)
        {
            accumulator[x] += (double)mFFTI[x] * mFFTI[x] + (double)mFFTQ[x] * mFFTQ[x];
        }
    }

    /**
     * Estimates the baud rate from the strongest spectral line of the two accumulated spectra
     */
    private void estimateBaudRate()
    {
        double binHz = mSampleRate / mBlockSize;
        int lowBin = (int)Math.ceil(LOWEST_RATE / binHz);
        int highBin = (int)Math.min(mBlockSize / 2 - LINE_NEIGHBORHOOD - 1,
            Math.floor(Math.max(mBandwidth * 1.2, 2000.0) / binHz));

        if(highBin <= lowBin + 4)
        {
            return;
        }

        double[] envelope = findLine(mEnvelopeSpectrum, lowBin, highBin);
        double[] discriminator = findLine(mDiscriminatorSpectrum, lowBin, highBin);
        double[] line = envelope[1] >= discriminator[1] ? envelope : discriminator;
        double rate = line[0] * binHz;
        double[] spectrum = line == envelope ? mEnvelopeSpectrum : mDiscriminatorSpectrum;

        //Prefer the fundamental when the line at half the rate is also strong, e.g. a harmonic was strongest
        int halfBin = (int)Math.round(line[0] / 2.0);

        if(halfBin >= lowBin)
        {
            double halfStrength = Math.max(strengthAt(spectrum, halfBin), Math.max(strengthAt(spectrum, halfBin - 1),
                strengthAt(spectrum, halfBin + 1)));

            if(halfStrength > 4.0 && halfStrength > line[1] * 0.3)
            {
                rate /= 2.0;
                line[1] = halfStrength;
            }
        }

        //A tone, rather than symbols: the linear discriminator has the line, or half of it (a squared tone), or the rate
        //is too high for the occupied bandwidth
        int bin = (int)Math.round(rate / binHz);
        double linear = Math.max(lineStrength(mLinearSpectrum, bin),
            lineStrength(mLinearSpectrum, (int)Math.round(rate / 2.0 / binHz)));
        boolean tone = (linear > TONE_LINE_RATIO && linear > line[1]) || (mSignalFound && rate > mBandwidth * 1.5);

        if(tone)
        {
            mToneRate = rate;
            mBaudRate = 0.0;
            mBaudStrength = 0.0;
            return;
        }

        mToneRate = 0.0;

        for(double common: COMMON_RATES)
        {
            if(Math.abs(rate - common) <= common * 0.02)
            {
                rate = common;
                break;
            }
        }

        mBaudRate = rate;
        mBaudStrength = line[1];
    }

    /**
     * Finds the bin between the bins that stands highest above its neighborhood, and its strength.
     * @return interpolated bin and strength ratio
     */
    private static double[] findLine(double[] spectrum, int lowBin, int highBin)
    {
        int peak = lowBin;
        double strength = 0.0;

        for(int x = lowBin; x <= highBin; x++)
        {
            double candidate = strengthAt(spectrum, x);

            if(candidate > strength && spectrum[x] >= spectrum[x - 1] && spectrum[x] >= spectrum[x + 1])
            {
                strength = candidate;
                peak = x;
            }
        }

        double alpha = spectrum[peak - 1];
        double beta = spectrum[peak];
        double gamma = spectrum[peak + 1];
        double denominator = alpha - 2.0 * beta + gamma;
        double offset = denominator != 0 ? 0.5 * (alpha - gamma) / denominator : 0.0;
        return new double[]{peak + Math.max(-0.5, Math.min(0.5, offset)), strength};
    }

    /**
     * Strength of the strongest line within a bin of the bin
     */
    private static double lineStrength(double[] spectrum, int bin)
    {
        if(bin < 2 || bin >= spectrum.length - 2)
        {
            return 0.0;
        }

        return Math.max(strengthAt(spectrum, bin), Math.max(strengthAt(spectrum, bin - 1),
            strengthAt(spectrum, bin + 1)));
    }

    /**
     * Strength of a spectral line at the bin: the bin's power against the median of its neighborhood, leaving out the
     * bins next to it that the line's own energy spreads into.
     */
    private static double strengthAt(double[] spectrum, int bin)
    {
        int start = Math.max(1, bin - LINE_NEIGHBORHOOD);
        int end = Math.min(spectrum.length - 1, bin + LINE_NEIGHBORHOOD);
        double[] neighborhood = new double[end - start + 1];
        int count = 0;

        for(int x = start; x <= end; x++)
        {
            if(Math.abs(x - bin) > LINE_WIDTH)
            {
                neighborhood[count++] = spectrum[x];
            }
        }

        if(count == 0)
        {
            return 0.0;
        }

        Arrays.sort(neighborhood, 0, count);
        double median = neighborhood[count / 2];
        return median > 0 ? spectrum[bin] / median : 0.0;
    }

    /**
     * Collects 20 ms frames of the envelope's variance, the AM audio energy, while the signal is gated on.
     */
    private void processEnvelopeVoice()
    {
        for(int x = 0; x < mBlockSize; x++)
        {
            double magnitude = Math.sqrt(mBlockI[x] * mBlockI[x] + mBlockQ[x] * mBlockQ[x]);
            mEnvelopeFrameSum += magnitude;
            mEnvelopeFrameSquares += magnitude * magnitude;
            mEnvelopeFrameCount++;

            if(mEnvelopeFrameCount == mEnvelopeFrame)
            {
                double mean = mEnvelopeFrameSum / mEnvelopeFrameCount;
                double variance = mEnvelopeFrameSquares / mEnvelopeFrameCount - mean * mean;
                mEnvelopeFrameSum = 0.0;
                mEnvelopeFrameSquares = 0.0;
                mEnvelopeFrameCount = 0;

                if(mGated && mean > 0)
                {
                    //Modulation energy relative to the carrier, so that fading doesn't look like syllables
                    mAMVoiceFrames[mAMVoiceFrameCount++] = Math.max(variance / (mean * mean), 1E-9);

                    if(mAMVoiceFrameCount == VOICE_WINDOW_FRAMES)
                    {
                        mAMVoiceSpreadSum += spreadDb(mAMVoiceFrames);
                        mAMVoiceWindows++;
                        mAMVoiceFrameCount = 0;
                    }
                }
            }
        }
    }

    /**
     * Processes 8 kHz FM demodulated audio for the voice measurement
     */
    public void receiveAudio(float[] audio)
    {
        for(float sample: audio)
        {
            double filtered = mAudioHighPass.filter(sample);
            mAudioFrameEnergy += filtered * filtered;
            mAudioFrameCount++;

            if(mGated)
            {
                mAudioBuffer[mAudioBufferPointer++] = (float)filtered;

                if(mAudioBufferPointer == AUDIO_FFT_SIZE)
                {
                    mAudioBufferPointer = 0;
                    accumulateAudioSpectrum();
                }
            }

            if(mAudioFrameCount == AUDIO_FRAME)
            {
                double energy = mAudioFrameEnergy / AUDIO_FRAME;
                mAudioFrameEnergy = 0.0;
                mAudioFrameCount = 0;

                if(mGated)
                {
                    mFMVoiceFrames[mFMVoiceFrameCount++] = Math.max(energy, 1E-12);

                    if(mFMVoiceFrameCount == VOICE_WINDOW_FRAMES)
                    {
                        mFMVoiceSpreadSum += spreadDb(mFMVoiceFrames);
                        mFMVoiceWindows++;
                        mFMVoiceFrameCount = 0;
                    }
                }
            }
        }
    }

    /**
     * Adds the audio buffer's power spectrum to the audio spectrum.  Loud frames weigh the most, so the spectrum is
     * mostly of the speech.
     */
    private void accumulateAudioSpectrum()
    {
        float[] i = new float[AUDIO_FFT_SIZE];
        float[] q = new float[AUDIO_FFT_SIZE];

        for(int x = 0; x < AUDIO_FFT_SIZE; x++)
        {
            i[x] = mAudioBuffer[x] * mAudioWindow[x];
        }

        mAudioFFT.forward(i, q);

        for(int x = 0; x < mAudioSpectrum.length; x++)
        {
            mAudioSpectrum[x] += (double)i[x] * i[x] + (double)q[x] * q[x];
        }
    }

    /**
     * Spectral centroid in Hertz of the FM audio between 300 and 3400 Hz, or NaN.  Speech has most of its energy below
     * 1500 Hz; speech inverted by a voice inversion scrambler has it above.
     */
    private double getAudioCentroid()
    {
        double binHz = AUDIO_SAMPLE_RATE / AUDIO_FFT_SIZE;
        double weighted = 0.0;
        double total = 0.0;

        for(int x = (int)Math.ceil(300.0 / binHz); x <= Math.min(mAudioSpectrum.length - 1, (int)(3400.0 / binHz)); x++)
        {
            weighted += mAudioSpectrum[x] * x * binHz;
            total += mAudioSpectrum[x];
        }

        return total > 0 ? weighted / total : Double.NaN;
    }

    /**
     * Spread of the frame energies in dB: the difference between the 90th and 10th percentiles
     */
    private static double spreadDb(double[] frames)
    {
        double[] sorted = frames.clone();
        Arrays.sort(sorted);
        double high = sorted[(int)(sorted.length * 0.9)];
        double low = sorted[(int)(sorted.length * 0.1)];
        return 10.0 * Math.log10(high / low);
    }

    /**
     * Context of the heuristic results from the analyzer
     * @param centerOffset of the signal from the analyzed frequency, by which the analyzer shifted it, in Hertz
     * @param frequency analyzed in Hertz, or 0 when it isn't known
     * @param wideband survey result of the spectrum around the frequency, or null
     * @param protocol highest scoring protocol after candidate scoring, or null
     */
    public record Context(double centerOffset, long frequency, WidebandSurvey.Result wideband, CandidateResult protocol)
    {
        public static final Context NONE = new Context(0.0, 0, null);

        public Context(double centerOffset, long frequency, WidebandSurvey.Result wideband)
        {
            this(centerOffset, frequency, wideband, null);
        }
    }

    /** Estimated symbol rate, snapped to a common rate when within two percent. */
    double getBaudRate()
    {
        return mBaudRate;
    }

    /**
     * Current heuristic results, in display order
     */
    public List<HeuristicResult> getResults()
    {
        return getResults(Context.NONE);
    }

    /**
     * Current heuristic results, in display order
     * @param context from the analyzer
     */
    public List<HeuristicResult> getResults(Context context)
    {
        List<HeuristicResult> results = new ArrayList<>();
        WidebandSurvey.Result wideband = context.wideband();
        boolean inWideband = wideband != null && wideband.isWideband();

        //Signal present
        if(mSignalFound)
        {
            results.add(new HeuristicResult(Heuristic.SIGNAL, ramp(mSnr, 3.0, 13.0), "SNR " +
                DB_FORMAT.format(mSnr) + " dB \u00B7 " + KHZ_FORMAT.format(mBandwidth / 1000.0) + " kHz wide"));
        }
        else if(inWideband)
        {
            results.add(new HeuristicResult(Heuristic.SIGNAL, 1.0, "Fills the channel: part of a wideband signal"));
        }
        else
        {
            results.add(new HeuristicResult(Heuristic.SIGNAL, 0.0, "None above the floor: noise, or a signal " +
                "that fills the " + KHZ_FORMAT.format(mBandwidth / 1000.0) + " kHz passband"));
        }

        double baudStrengthDb = baudStrengthDb();
        boolean narrow = mBandwidth <= 300.0;
        double bauded = baudConfidence(baudStrengthDb);
        BurstTracker.Activity activity = getActivity(bauded >= 0.5 || inWideband);

        if(mGatedBlocks == 0)
        {
            for(Heuristic heuristic: Heuristic.values())
            {
                if(heuristic == Heuristic.SIGNAL)
                {
                    continue;
                }

                if(heuristic == Heuristic.WIDEBAND && inWideband)
                {
                    results.add(new HeuristicResult(heuristic, 1.0, wideband.description()));
                }
                else if(heuristic == Heuristic.CONTINUOUS)
                {
                    results.add(inWideband ? new HeuristicResult(heuristic, 0.0, "Part of a wideband signal") :
                        activityResult(activity, null));
                }
                else
                {
                    results.add(new HeuristicResult(heuristic, heuristic == Heuristic.FREQUENCY_ERROR ? Double.NaN :
                        0.0, null));
                }
            }

            return results;
        }

        //Envelope: variation beyond what noise adds at the measured SNR
        double snrLinear = Double.isNaN(mSnr) ? 1000.0 : Math.pow(10.0, mSnr / 10.0);
        double envelopeVariation = mEnvelopeVariations.count() > 0 ? mEnvelopeVariations.median() -
            1.0 / (2.0 * snrLinear) : 0.0;
        double constantEnvelope = 1.0 - ramp(envelopeVariation, 0.02, 0.08);
        double gaussian = getGaussianity(snrLinear);

        //The RF symbol detector cannot see the audio modem clock. Keying the modem on and off can
        //look like AM speech. Prefer a confirmed audio clock without feeding it to the RF classifiers.
        CandidateResult protocol = context.protocol();
        boolean modem = protocol != null && protocol.score() >= 0.8 &&
            (AFSKMode.isModem(protocol.name()) || DataCandidate.Mode.matches(protocol.name()) ||
                DgpsCandidate.NAME.equals(protocol.name()) || PagingCandidate.matches(protocol.name()));

        //Voice: the larger of the FM audio and AM envelope syllabic spreads
        double fmSpread = mFMVoiceWindows > 0 ? mFMVoiceSpreadSum / mFMVoiceWindows : 0.0;
        double amSpread = mAMVoiceWindows > 0 ? mAMVoiceSpreadSum / mAMVoiceWindows : 0.0;
        boolean am = amSpread > fmSpread;
        double spread = Math.max(amSpread, fmSpread);
        double voice = ramp(spread, 7.0, 13.0) * (1.0 - bauded) * (narrow || modem ? 0.0 : 1.0);
        results.add(new HeuristicResult(Heuristic.VOICE, voice, modem ? null : (am ? "AM" : "FM") + " \u00B7 " +
            DB_FORMAT.format(spread) + " dB syllabic spread"));

        //Inverted voice: FM voice with its audio spectrum turned upside down
        double centroid = getAudioCentroid();
        double inverted = am ? 0.0 : voice * ramp(centroid, INVERTED_CENTROID_LOW, INVERTED_CENTROID_HIGH);
        results.add(new HeuristicResult(Heuristic.INVERTED_VOICE, inverted, Double.isNaN(centroid) ? null :
            "Audio centroid " + RATE_FORMAT.format(centroid) + " Hz" + (inverted >= 0.5 ? ": speech spectrum " +
            "inverted" : "")));

        String baudValue = mBaudRate > 0 ? RATE_FORMAT.format(mBaudRate) + " baud \u00B7 line " +
            DB_FORMAT.format(baudStrengthDb) + " dB" : (mToneRate > 0 ? "Tone at " + RATE_FORMAT.format(mToneRate) +
            " Hz, not symbols" : null);
        results.add(modem ? new HeuristicResult(Heuristic.BAUDED, protocol.score(), protocol.details()) :
            new HeuristicResult(Heuristic.BAUDED, bauded, baudValue));

        //Modulation from the symbol statistics
        SymbolStatistics.Levels levels = mSymbols.hasMeasurements() ? mSymbols.getLevels() :
            SymbolStatistics.Levels.NONE;
        PowerLineDetector.Classification powerLines = getPowerLines(bauded, levels);
        Modulation modulation = classify(bauded, constantEnvelope, levels, powerLines);
        results.add(new HeuristicResult(Heuristic.FSK, modulation.fsk(), modulation.fskValue()));
        results.add(new HeuristicResult(Heuristic.PSK, modulation.psk(), modulation.pskValue() + " \u00B7 envelope " +
            "variation " + DB_FORMAT.format(Math.max(0.0, envelopeVariation) * 100.0) + "%"));

        //Carrier: very narrow, constant envelope
        results.add(new HeuristicResult(Heuristic.CARRIER, narrow ? constantEnvelope : 0.0,
            narrow ? RATE_FORMAT.format(mBandwidth) + " Hz wide" : null));

        //Wideband or noise-like: in a wideband signal, or a Gaussian envelope without symbols or voice
        results.add(widebandResult(wideband, gaussian, bauded, voice));

        //Fingerprint
        BurstTracker.Burst burst = activity.burst();
        boolean tdma = burst != null && tdmaScore(burst) >= 0.5;
        //Protocol-specific sync is stronger evidence than a generic modulation match.
        if(protocol != null && protocol.score() > 0 &&
            (HvdSmrCandidate.NAME.equals(protocol.name()) || IdenCandidate.NAME.equals(protocol.name()) ||
                OpenSkyCandidate.NAME.equals(protocol.name()) || MixedP25.NAME.equals(protocol.name())))
        {
            results.add(new HeuristicResult(Heuristic.FINGERPRINT, protocol.score(), "Consistent with " + protocol.name()));
        }
        else
        {
            ProtocolFingerprint.Measurements measurements = new ProtocolFingerprint.Measurements(mBaudRate, bauded,
                modulation.fsk(), modulation.psk(), modulation.pskOrder(), modulation.levelCount(levels),
                levels.deviation(), tdma ? burst.period() : 0.0);
            results.add(fingerprintResult(ProtocolFingerprint.match(measurements), bauded));
        }

        //Transmission
        String kind = bauded >= 0.5 ? "a control channel or continuous data" : (voice >= 0.5 ?
            "one long transmission, or a repeater with a long hang time" : null);
        results.add(inWideband ? new HeuristicResult(Heuristic.CONTINUOUS, 0.0, "Part of a wideband signal") :
            activityResult(activity, kind));
        results.add(burstResult(burst));
        results.add(simulcastResult(modulation, levels, snrLinear, bauded, tdma));
        results.add(frequencyResult(context, modulation, levels, powerLines));
        return results;
    }

    /**
     * Normalized envelope kurtosis: 0 for a constant envelope at the measured SNR, 1 for a Gaussian (noise-like)
     * signal such as OFDM, and in between for linear modulations
     */
    private double getGaussianity(double snrLinear)
    {
        if(mKurtosis.count() == 0)
        {
            return 0.0;
        }

        double kurtosis = mKurtosis.median();

        //A constant envelope signal in Gaussian noise: (r^2 + 4r + 2) / (r + 1)^2
        double r = snrLinear;
        double constant = (r * r + 4.0 * r + 2.0) / ((r + 1.0) * (r + 1.0));
        return Math.max(0.0, Math.min(1.5, (kurtosis - constant) / Math.max(0.05, 2.0 - constant)));
    }

    /**
     * Classification of the power lines, once there are enough blocks.
     *
     * Each line of a pair (pi/4 QPSK, MSK, FSK tones) also stands alone, and pairs are searched at the baud rate, so a
     * single line is trusted only when the baud rate is clear, or when the next power up confirms it with a line at
     * twice its position.  Otherwise, a wrong baud rate would turn one line of a pair into a single line.
     *
     * A single line isn't trusted on a signal with 2 or 4 clear FSK levels either: a control channel that repeats the
     * same frames has a line spectrum, so it has lines in every power, and an FSK level held through a run of symbols
     * is a tone with lines at multiples of it.
     *
     * @param bauded score of the baud rate
     * @param levels of the symbols
     */
    private PowerLineDetector.Classification getPowerLines(double bauded, SymbolStatistics.Levels levels)
    {
        if(mPowerLines.getBlocks() < MIN_BAUD_BLOCKS)
        {
            return PowerLineDetector.Classification.NONE;
        }

        //The discriminator's mean offset decides a reading that the lines leave ambiguous
        double prior = mFrequencyCount > 0 ? mFrequencySum / mFrequencyCount : Double.NaN;
        PowerLineDetector.Classification classification = mPowerLines.detect(mBaudRate).classify(prior);
        PowerLineDetector.Line line = classification.line();

        if(line != null && !line.pair() && ((!classification.confirmed() && bauded < 0.5) ||
            ((levels.count() == 2 || levels.count() == 4) && levels.clarity() >= FSK_LEVEL_CLARITY)))
        {
            return PowerLineDetector.Classification.NONE;
        }

        return classification;
    }

    /**
     * Ordinal name of a power: 2nd, 4th or 8th
     */
    private static String ordinal(int power)
    {
        return switch(power)
        {
            case 1 -> "1st";
            case 2 -> "2nd";
            default -> power + "th";
        };
    }

    /**
     * Modulation classification
     * @param fsk score
     * @param psk score
     * @param pskOrder phase changes of a PSK signal, or 0
     * @param fskValue description
     * @param pskValue description
     * @param msk indicates MSK or GMSK: binary FSK whose symbol level histogram doesn't show its two levels
     */
    private record Modulation(double fsk, double psk, int pskOrder, String fskValue, String pskValue, boolean msk)
    {
        /**
         * FSK levels for the fingerprints
         */
        int levelCount(SymbolStatistics.Levels levels)
        {
            return msk ? 2 : levels.count();
        }
    }

    /**
     * Classifies the modulation of a bauded signal.
     *
     * Both FSK and PSK signals can have strong differential phase coherence (P25 C4FM's frequency levels make the same
     * phase changes as pi/4 DQPSK), and multipath and simulcast vary the envelope of an FSK signal.  So the PSK measure
     * needs strong coherence with a varying envelope, and the FSK measure needs clear symbol levels (the frequency held
     * through the symbol) or a constant envelope, less the PSK measure.
     *
     * A single spectral line in the 2nd, 4th or 8th power of the signal is PSK evidence on its own, and gives the
     * order: an FSK signal's powers have lines at multiples of its levels, not at its center.  The pair of 4th power
     * lines of pi/4 QPSK gives the order but not the modulation, because C4FM makes it too.
     */
    private Modulation classify(double bauded, double constantEnvelope, SymbolStatistics.Levels levels,
                                PowerLineDetector.Classification powerLines)
    {
        double coherence2 = mSymbols.getCoherence2();
        double coherence4 = mSymbols.getCoherence4();
        double coherence8 = mSymbols.getCoherence8();
        int order = 0;
        double coherence = 0.0;

        if(coherence2 >= PSK_COHERENCE)
        {
            order = 2;
            coherence = coherence2;
        }
        else if(coherence4 >= PSK_COHERENCE)
        {
            order = 4;
            coherence = coherence4;
        }
        else if(coherence8 >= PSK_COHERENCE)
        {
            order = 8;
            coherence = coherence8;
        }

        String pskLabel = switch(order)
        {
            case 2 -> "DBPSK";
            case 4 -> mSymbols.isShifted4() ? "\u03C0/4 DQPSK" : "DQPSK";
            case 8 -> "D8PSK";
            default -> "No phase coherence";
        };

        //Power lines: the constellation, from the lowest power with a line
        PowerLineDetector.Pattern pattern = powerLines.pattern();
        double lineScore = 0.0;
        String lineValue = "";

        if(pattern.getPskOrder() > 0)
        {
            int coherenceOrder = order;
            order = pattern.getPskOrder();
            coherence = switch(order)
            {
                case 2 -> coherence2;
                case 4 -> coherence4;
                default -> coherence8;
            };
            PowerLineDetector.Line line = powerLines.line();

            //An ambiguous reading leaves the label to the symbols
            if(powerLines.ambiguous())
            {
                pskLabel = coherenceOrder == order ? pskLabel : pattern.getLabel();
                lineValue = " \u00B7 " + ordinal(line.power()) + " power lines " + DB_FORMAT.format(line.strengthDb()) +
                    " dB, single or pair";
            }
            else
            {
                pskLabel = pattern == PowerLineDetector.Pattern.PI4_QPSK ? "\u03C0/4 DQPSK" : pattern.getLabel();
                lineValue = " \u00B7 " + ordinal(line.power()) + " power line" + (line.pair() ? " pair " : " ") +
                    DB_FORMAT.format(line.strengthDb()) + " dB";
            }

            //C4FM makes the same pair of lines as pi/4 QPSK, and the pair is also a QPSK line with its sidebands when
            //the reading is ambiguous
            if(pattern != PowerLineDetector.Pattern.PI4_QPSK && !powerLines.ambiguous())
            {
                lineScore = ramp(line.strengthDb(), POWER_LINE_LOW_DB, POWER_LINE_HIGH_DB);
            }
        }

        //MSK and GMSK (e.g. TETRAPOL, AIS) are binary continuous phase FSK with a modulation index of 1/2: the phase
        //moves a quarter turn each symbol, so d^4 is coherent as for DQPSK, and GMSK's Gaussian filter smears the
        //symbol levels so they're never clear.  The pair of 2nd power lines and the constant envelope identify it:
        //offset QPSK, which makes a similar pair, has a varying envelope.
        boolean msk = pattern == PowerLineDetector.Pattern.MSK && !powerLines.ambiguous() && constantEnvelope >= 0.5;

        //PSK evidence beyond the envelope: strong coherence without clear levels of the same order.  An FSK signal
        //with PSK-like phase changes holds its levels through the symbol, so they're clear.
        //Before the level histogram has enough symbols, it's half the evidence
        double unclearLevels = msk ? 0.0 : levels.count() > 0 ? 1.0 - ramp(levels.clarity(), 0.3, FSK_LEVEL_CLARITY) :
            0.5;
        //A single power line is PSK evidence even without a baud line: OQPSK's envelope barely varies
        double psk = Math.max(lineScore, bauded * ramp(coherence, PSK_COHERENCE, PSK_COHERENCE + 0.25) *
            Math.max(1.0 - constantEnvelope, unclearLevels));
        double levelScore = levels.count() == 2 || levels.count() == 4 ? ramp(levels.clarity(), 0.2, 0.6) :
            (levels.count() > 0 ? 0.5 * ramp(levels.clarity(), 0.2, 0.6) : 0.0);
        double fsk = bauded * Math.max(levelScore, constantEnvelope * (levels.count() > 0 ? 1.0 : 0.5)) *
            (1.0 - psk);

        String fskValue = levels.count() > 0 && psk < 0.5 && bauded >= 0.5 ? levels.count() + " levels \u00B7 \u00B1" +
            RATE_FORMAT.format(levels.deviation()) + " Hz \u00B7 clarity " +
            DB_FORMAT.format(levels.clarity() * 100.0) + "%" : null;

        if(msk && psk < 0.5 && bauded >= 0.5)
        {
            //Two levels, whatever the smeared histogram shows
            fskValue = "MSK / GMSK \u00B7 2 levels" + (levels.count() >= 2 ? " \u00B7 \u00B1" +
                RATE_FORMAT.format(levels.deviation()) + " Hz" : "") + " \u00B7 " + ordinal(powerLines.line().power()) +
                " power line pair";
        }
        else if(fskValue != null && (pattern == PowerLineDetector.Pattern.MSK ||
            pattern == PowerLineDetector.Pattern.FSK_TONES))
        {
            fskValue += " \u00B7 " + pattern.getLabel() + ": " + ordinal(powerLines.line().power()) +
                " power line pair";
        }

        String pskValue = pskLabel + (order > 0 ? " \u00B7 coherence " + DB_FORMAT.format(coherence * 100.0) + "%" :
            "") + lineValue;
        return new Modulation(fsk, psk, psk >= 0.5 ? order : 0, fskValue, pskValue, msk && fsk >= 0.5);
    }

    private double baudStrengthDb()
    {
        return mBaudStrength > 0 ? 10.0 * Math.log10(mBaudStrength) : 0.0;
    }

    private double baudConfidence(double strength)
    {
        return mBaudRate > 0 && !(mBandwidth <= 300.0) ? ramp(strength, 5.0, 11.0) : 0.0;
    }

    /** Maintain the same burst measurement intervals as periodic modulation scoring. */
    void updateActivity()
    {
        getActivity(baudConfidence(baudStrengthDb()) >= 0.5);
    }

    /**
     * Activity of the signal, measured at most once a second of signal
     */
    private BurstTracker.Activity getActivity(boolean present)
    {
        double seconds = mBursts.getSeconds();

        if(mActivity == null || seconds - mActivitySeconds >= 1.0)
        {
            mActivity = mBursts.measure(present);
            mActivitySeconds = seconds;
        }

        return mActivity;
    }

    /**
     * @param kind of transmission that a continuous signal suggests, or null
     */
    private HeuristicResult activityResult(BurstTracker.Activity activity, String kind)
    {
        if(activity.seconds() <= 0)
        {
            return new HeuristicResult(Heuristic.CONTINUOUS, 0.0, null);
        }

        String seconds = RATE_FORMAT.format(activity.seconds()) + " s";

        if(activity.transmissions().isEmpty())
        {
            return new HeuristicResult(Heuristic.CONTINUOUS, 0.0, "Not on the air in " + seconds);
        }

        double score = ramp(activity.onShare(), 0.8, 0.95);

        if(activity.isContinuous())
        {
            return new HeuristicResult(Heuristic.CONTINUOUS, score, "On the air all " + seconds +
                (kind != null ? ": " + kind : ""));
        }

        int count = activity.transmissions().size();
        return new HeuristicResult(Heuristic.CONTINUOUS, score, "On the air " +
            DB_FORMAT.format(activity.onShare() * 100.0) + "% of " + seconds + " \u00B7 " + count +
            (count == 1 ? " transmission of " : " transmissions averaging ") +
            KHZ_FORMAT.format(activity.meanTransmission()) + " s");
    }

    /**
     * TDMA score of bursts: regular, and enough of them
     */
    private static double tdmaScore(BurstTracker.Burst burst)
    {
        return ramp(burst.regularity(), 0.4, 0.8) * ramp(burst.count(), 6.0, 20.0);
    }

    private HeuristicResult burstResult(BurstTracker.Burst burst)
    {
        if(burst == null)
        {
            return new HeuristicResult(Heuristic.TDMA, 0.0, null);
        }

        double score = tdmaScore(burst);

        //An irregular pattern is fades or keying, not TDMA
        if(score < 0.3)
        {
            return new HeuristicResult(Heuristic.TDMA, 0.0, null);
        }

        double periodMillis = burst.period() * 1000.0;
        String value = RATE_FORMAT.format(burst.length() * 1000.0) + " ms bursts every " +
            KHZ_FORMAT.format(periodMillis) + " ms";

        if(score >= 0.5)
        {
            if(Math.abs(periodMillis - 60.0) <= 3.0)
            {
                value += ": 2-slot TDMA (DMR, P25 Phase 2)";
            }
            else if(Math.abs(periodMillis - 56.67) <= 2.5)
            {
                value += ": 4-slot TDMA (TETRA)";
            }
        }

        return new HeuristicResult(Heuristic.TDMA, score, value);
    }

    private HeuristicResult widebandResult(WidebandSurvey.Result wideband, double gaussian, double bauded, double voice)
    {
        if(wideband != null && wideband.isWideband())
        {
            return new HeuristicResult(Heuristic.WIDEBAND, 1.0, wideband.description());
        }

        if(!mSignalFound)
        {
            return new HeuristicResult(Heuristic.WIDEBAND, 0.0, null);
        }

        //Needs a strong signal: at a low SNR, the noise makes the envelope Gaussian
        double score = gaussian <= GAUSSIAN_MAX ? ramp(gaussian, 0.6, 0.9) * ramp(mSnr, 10.0, 15.0) *
            (1.0 - bauded) * (1.0 - voice) : 0.0;
        return new HeuristicResult(Heuristic.WIDEBAND, score, "Envelope " + DB_FORMAT.format(gaussian * 100.0) +
            "% Gaussian" + (score >= 0.5 ? ", no symbols: OFDM or spread spectrum" : ""));
    }

    private HeuristicResult fingerprintResult(List<ProtocolFingerprint.Match> matches, double bauded)
    {
        if(matches.isEmpty())
        {
            return new HeuristicResult(Heuristic.FINGERPRINT, 0.0, bauded >= 0.5 ? "Matches no known protocol" : null);
        }

        StringBuilder names = new StringBuilder("Consistent with ");

        for(int x = 0; x < Math.min(5, matches.size()); x++)
        {
            if(x > 0)
            {
                names.append(", ");
            }

            names.append(matches.get(x).fingerprint().name());
        }

        return new HeuristicResult(Heuristic.FINGERPRINT, matches.get(0).score(), names.toString());
    }

    /**
     * Simulcast or multipath, on a digital signal: the symbols are distorted beyond what the noise explains, or the
     * in-band spectrum shape changes over time (moving frequency selective fades).
     *
     * <ul>
     * <li>PSK: the d^4 differential phase coherence against the coherence that the SNR allows, exp(-8 / SNR) for
     * Gaussian phase noise.  Delayed copies of the signal from other transmitters smear the phase changes.</li>
     * <li>FSK: an eye opening of the symbol levels below 45%, at an SNR where noise doesn't close the eye.</li>
     * <li>Spectrum shape variation, on a continuous (not TDMA) signal, whose spectrum is otherwise steady.</li>
     * </ul>
     */
    private HeuristicResult simulcastResult(Modulation modulation, SymbolStatistics.Levels levels, double snrLinear,
                                            double bauded, boolean tdma)
    {
        if(bauded < 0.5 || !mSignalFound)
        {
            return new HeuristicResult(Heuristic.SIMULCAST, 0.0, null);
        }

        double score = 0.0;
        StringBuilder value = new StringBuilder();

        if(modulation.psk() >= 0.5)
        {
            //Phase noise of the differential at the symbol instants, with the occupied bandwidth SNR: exp(-8 / SNR)
            //for Gaussian phase noise, which measures 6 dB pessimistic against strong single site signals
            double expected = Math.exp(-2.0 / snrLinear);
            double coherence = mSymbols.getCoherence4();
            score = ramp(expected - coherence, 0.15, 0.4) * ramp(mSnr, 15.0, 20.0);
            value.append("Phase coherence ").append(DB_FORMAT.format(coherence * 100.0)).append("% of ")
                .append(DB_FORMAT.format(expected * 100.0)).append("% expected");
        }
        //GMSK's Gaussian filter closes the eye by design
        else if(modulation.fsk() >= 0.5 && levels.count() >= 2 && !modulation.msk())
        {
            score = ramp(-levels.eyeOpening(), -0.45, -0.25) * ramp(mSnr, 15.0, 20.0);
            value.append("Eye opening ").append(DB_FORMAT.format(levels.eyeOpening() * 100.0)).append("%");
        }

        double variation = tdma ? Double.NaN : getShapeVariation();

        if(!Double.isNaN(variation))
        {
            score = Math.max(score, ramp(variation, SHAPE_VARIATION_LOW, SHAPE_VARIATION_HIGH));
            value.append(value.isEmpty() ? "" : " \u00B7 ").append("spectrum shape varies ")
                .append(KHZ_FORMAT.format(variation)).append(" dB");
        }

        return new HeuristicResult(Heuristic.SIMULCAST, score, value.isEmpty() ? null : value.toString());
    }

    /**
     * Carrier frequency: the analyzer's center offset plus the residual offset of the centered signal, from a power
     * line, the midpoint of the FSK levels or the mean of the discriminator.  When the analyzed frequency is known, the
     * error is from the nearest channel of the raster: 2.5 kHz below 300 MHz, 6.25 kHz above.
     */
    private HeuristicResult frequencyResult(Context context, Modulation modulation, SymbolStatistics.Levels levels,
                                            PowerLineDetector.Classification powerLines)
    {
        if(!mSignalFound || mFrequencyCount == 0)
        {
            mCarrierOffset = Double.NaN;
            return new HeuristicResult(Heuristic.FREQUENCY_ERROR, Double.NaN, null);
        }

        double mean = mFrequencySum / mFrequencyCount;
        double residual = modulation.fsk() >= 0.5 && levels.count() >= 2 ? levels.center() : mean;

        //The MSK line pair is centered on the carrier.  The midpoint of GMSK's smeared levels isn't.
        if(modulation.msk())
        {
            residual = powerLines.carrierOffset();
        }

        //A PSK power line is the most precise: a fraction of a Hertz.  The other lines of an FSK signal can be tones at
        //its levels or lines of its repeated data, but C4FM's pi/4 QPSK pair holds when the 8th power confirms it.  An
        //ambiguous reading is the one nearest the mean of the discriminator, so when it's far from the mean, neither
        //reading is trusted.
        boolean pskLine = modulation.psk() >= 0.5 && powerLines.pattern().getPskOrder() > 0;
        boolean c4fmPair = powerLines.pattern() == PowerLineDetector.Pattern.PI4_QPSK && powerLines.confirmed();

        if((pskLine || c4fmPair) && (!powerLines.ambiguous() ||
            Math.abs(powerLines.carrierOffset() - mean) <= mBaudRate / 16.0))
        {
            residual = powerLines.carrierOffset();
        }

        double offset = context.centerOffset() + residual;
        mCarrierOffset = offset;

        if(context.frequency() <= 0)
        {
            return new HeuristicResult(Heuristic.FREQUENCY_ERROR, Double.NaN, "Carrier " +
                OFFSET_FORMAT.format(Math.round(offset)) + " Hz from the analyzed frequency");
        }

        double carrier = context.frequency() + offset;
        double channel = getRasterChannel(carrier);
        double error = carrier - channel;

        if(Double.isNaN(channel))
        {
            return new HeuristicResult(Heuristic.FREQUENCY_ERROR, Double.NaN, "Carrier at " +
                MHZ_FORMAT.format(carrier / 1E6) + " MHz, between channels");
        }

        return new HeuristicResult(Heuristic.FREQUENCY_ERROR, Double.NaN, OFFSET_FORMAT.format(Math.round(error)) + " Hz (" +
            PPM_FORMAT.format(error / channel * 1E6) + " ppm) from " + MHZ_FORMAT.format(channel / 1E6) + " MHz");
    }

    /**
     * Carrier offset from the analyzed frequency in Hertz, from the latest results, or NaN when it isn't measured
     */
    public double getCarrierOffset()
    {
        return mCarrierOffset;
    }

    /**
     * Channel on the raster (2.5 kHz below 300 MHz, 6.25 kHz above) nearest the carrier, or NaN when the carrier is
     * between channels
     */
    public static double getRasterChannel(double carrier)
    {
        double raster = carrier < 300_000_000.0 ? 2500.0 : 6250.0;
        double channel = Math.round(carrier / raster) * raster;
        return Math.abs(carrier - channel) > raster * 0.3 ? Double.NaN : channel;
    }

    /**
     * Channel frequency for the carrier: the raster channel, or the carrier to the nearest 100 Hz when it's between
     * channels
     * @param frequency analyzed, in Hertz
     * @param carrierOffset of the carrier from the analyzed frequency, in Hertz
     */
    public static long getChannelFrequency(long frequency, double carrierOffset)
    {
        double carrier = frequency + (Double.isNaN(carrierOffset) ? 0.0 : carrierOffset);
        double channel = getRasterChannel(carrier);
        return Double.isNaN(channel) ? Math.round(carrier / 100.0) * 100 : Math.round(channel);
    }

    /**
     * Linear ramp from 0 at the low value to 1 at the high value
     */
    private static double ramp(double value, double low, double high)
    {
        if(Double.isNaN(value))
        {
            return 0.0;
        }

        return Math.max(0.0, Math.min(1.0, (value - low) / (high - low)));
    }

    /**
     * Histogram of values over a range, for their median without keeping every value
     */
    private static class MedianHistogram
    {
        private final double mLow;
        private final double mBinWidth;
        private final long[] mBins;
        private long mCount;

        MedianHistogram(double low, double high, int bins)
        {
            mLow = low;
            mBinWidth = (high - low) / bins;
            mBins = new long[bins];
        }

        void add(double value)
        {
            int bin = (int)((value - mLow) / mBinWidth);
            mBins[Math.max(0, Math.min(mBins.length - 1, bin))]++;
            mCount++;
        }

        long count()
        {
            return mCount;
        }

        double median()
        {
            long half = (mCount + 1) / 2;
            long sum = 0;

            for(int x = 0; x < mBins.length; x++)
            {
                sum += mBins[x];

                if(sum >= half)
                {
                    return mLow + (x + 0.5) * mBinWidth;
                }
            }

            return mLow + mBins.length * mBinWidth;
        }
    }

    /**
     * Second order IIR filter section
     */
    private static class Biquad
    {
        private final double mB0, mB1, mB2, mA1, mA2;
        private double mX1, mX2, mY1, mY2;

        private Biquad(double b0, double b1, double b2, double a1, double a2)
        {
            mB0 = b0;
            mB1 = b1;
            mB2 = b2;
            mA1 = a1;
            mA2 = a2;
        }

        /**
         * Butterworth high-pass section
         */
        static Biquad highPass(double sampleRate, double cutoff)
        {
            double w = 2.0 * Math.PI * cutoff / sampleRate;
            double alpha = Math.sin(w) / (2.0 * Math.sqrt(0.5));
            double cos = Math.cos(w);
            double a0 = 1.0 + alpha;
            return new Biquad((1.0 + cos) / 2.0 / a0, -(1.0 + cos) / a0, (1.0 + cos) / 2.0 / a0,
                -2.0 * cos / a0, (1.0 - alpha) / a0);
        }

        double filter(double x)
        {
            double y = mB0 * x + mB1 * mX1 + mB2 * mX2 - mA1 * mY1 - mA2 * mY2;
            mX2 = mX1;
            mX1 = x;
            mY2 = mY1;
            mY1 = y;
            return y;
        }
    }
}
