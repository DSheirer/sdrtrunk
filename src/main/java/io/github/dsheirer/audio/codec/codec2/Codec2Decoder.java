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

package io.github.dsheirer.audio.codec.codec2;

import java.util.Arrays;
import java.util.Random;

/**
 * Codec 2 speech decoder for the 3200 and 1600 bits per second modes, producing 8 kHz audio.
 *
 * Codec 2 is an open, patent-free speech codec by David Rowe (VK5DGR).  This is an independent Java implementation of
 * the decoder for the published bit stream format.
 *
 * Speech is modelled as a sum of harmonics of the pitch frequency.  Each frame carries the pitch, the energy, a voicing
 * bit for each 10 ms, and the spectral envelope as line spectral pairs (LSPs) of a 10th order linear predictor.  The
 * decoder interpolates these to a model for each 10 ms, samples the envelope at the harmonics for their amplitudes and
 * phases, synthesizes the harmonics, and overlap-adds the results with a triangular window.
 */
public class Codec2Decoder
{
    /**
     * Samples in each 10 ms subframe
     */
    public static final int SUBFRAME_SAMPLES = 80;
    private static final int LPC_ORDER = 10;
    private static final double HERTZ_TO_RADIANS = Math.PI / 4000.0;
    //Pitch period range is 160 samples (50 Hz) to 20 samples (400 Hz)
    private static final double PITCH_MINIMUM = 2.0 * Math.PI / 160.0;
    private static final double PITCH_MAXIMUM = 2.0 * Math.PI / 20.0;
    private static final int PITCH_BITS = 7;
    private static final int ENERGY_BITS = 5;
    private static final double ENERGY_MINIMUM_DB = -10.0;
    private static final double ENERGY_MAXIMUM_DB = 40.0;
    private static final int DELTA_LSP_BITS = 5;
    //1600 mode LSP quantizers, each a uniform scale: bits, first value and step in Hertz
    private static final int[] LSP_BITS = {4, 4, 4, 4, 4, 4, 4, 3, 3, 2};
    private static final int[] LSP_FIRST = {225, 325, 500, 700, 950, 1100, 1500, 2300, 2500, 2900};
    private static final int[] LSP_STEP = {25, 25, 50, 100, 100, 100, 100, 100, 100, 200};
    //Minimum LSP separation in Hertz: the first three pairs, and the others
    private static final double LSP_SEPARATION_LOW = 50.0;
    private static final double LSP_SEPARATION_HIGH = 100.0;

    private static final int DFT_SIZE = 512;
    private static final int SPECTRUM_BINS = DFT_SIZE / 2;
    private static final double RADIANS_TO_BINS = DFT_SIZE / (2.0 * Math.PI);
    private static final double[] COSINE = new double[DFT_SIZE];
    //Formant postfilter
    private static final double POSTFILTER_BETA = 0.2;
    private static final double POSTFILTER_GAMMA = 0.5;
    private static final double BASS_BOOST = 1.4 * 1.4;
    private static final int BASS_BOOST_BINS = DFT_SIZE / 8;
    //Low pitched speakers: attenuates the first harmonic below 150 Hz
    private static final double LOW_PITCH = 150.0 * HERTZ_TO_RADIANS;
    private static final double LOW_PITCH_GAIN = 0.032;
    //Background noise postfilter: randomizes the phases of voiced harmonics below the background noise level
    private static final double BACKGROUND_THRESHOLD_DB = 40.0;
    private static final double BACKGROUND_BETA = 0.1;
    private static final double BACKGROUND_MARGIN_DB = 6.0;
    private static final double MAXIMUM_SAMPLE = 32767.0;
    private static final double PEAK_LIMIT = 30000.0;

    static
    {
        for(int x = 0; x < DFT_SIZE; x++)
        {
            COSINE[x] = Math.cos(2.0 * Math.PI * x / DFT_SIZE);
        }
    }

    private final Codec2Mode mMode;
    private final Random mRandom = new Random(1);
    private final double[] mOverlap = new double[SUBFRAME_SAMPLES];
    private double[] mPreviousLSP;
    private Model mPreviousModel;
    private double mExcitationPhase;
    private double mBackgroundEstimate;

    /**
     * Pitch, voicing and energy of the speech at a subframe
     * @param pitch fundamental frequency in radians per sample
     */
    private record Model(double pitch, boolean voiced, double energy)
    {
    }

    /**
     * Constructs an instance
     * @param mode to decode
     */
    public Codec2Decoder(Codec2Mode mode)
    {
        mMode = mode;
        reset();
    }

    /**
     * Resets to the initial state, ahead of decoding another transmission.
     */
    public final void reset()
    {
        mPreviousLSP = new double[LPC_ORDER];

        for(int x = 0; x < LPC_ORDER; x++)
        {
            mPreviousLSP[x] = x * Math.PI / (LPC_ORDER + 1);
        }

        mPreviousModel = new Model(PITCH_MINIMUM, false, 1.0);
        mExcitationPhase = 0.0;
        mBackgroundEstimate = 0.0;
        Arrays.fill(mOverlap, 0.0);
    }

    /**
     * Decodes a frame
     * @param data containing the frame
     * @param offset of the first of the 8 bytes of the frame
     * @return audio samples at 8 kHz in the range -1.0 to 1.0: 160 samples (3200 mode) or 320 samples (1600 mode)
     */
    public float[] decode(byte[] data, int offset)
    {
        BitReader reader = new BitReader(data, offset);
        int subframes = mMode.getSubframes();
        Model[] models = new Model[subframes];

        //The pitch and energy are sent for every second subframe.  The subframe before it only has a voicing bit.
        Model previous = mPreviousModel;

        for(int x = 0; x < subframes; x += 2)
        {
            boolean interpolatedVoiced = reader.read(1) == 1;
            boolean voiced = reader.read(1) == 1;
            double pitch = PITCH_MINIMUM + reader.read(PITCH_BITS) * (PITCH_MAXIMUM - PITCH_MINIMUM) / (1 << PITCH_BITS);
            double decibels = ENERGY_MINIMUM_DB + reader.read(ENERGY_BITS) *
                (ENERGY_MAXIMUM_DB - ENERGY_MINIMUM_DB) / (1 << ENERGY_BITS);
            Model current = new Model(pitch, voiced, Math.pow(10.0, decibels / 10.0));
            models[x] = interpolate(previous, current, interpolatedVoiced);
            models[x + 1] = current;
            previous = current;
        }

        double[] lsp = mMode == Codec2Mode.MODE_3200 ? readDeltaLSP(reader) : readScalarLSP(reader);
        float[] audio = new float[mMode.getSamplesPerFrame()];

        for(int x = 0; x < subframes; x++)
        {
            double weight = (x + 1.0) / subframes;
            double[] interpolated = new double[LPC_ORDER];

            for(int y = 0; y < LPC_ORDER; y++)
            {
                interpolated[y] = (1.0 - weight) * mPreviousLSP[y] + weight * lsp[y];
            }

            synthesize(models[x], toPredictor(interpolated), audio, x * SUBFRAME_SAMPLES);
        }

        mPreviousModel = previous;
        mPreviousLSP = lsp;
        return audio;
    }

    /**
     * Interpolates the model midway between two models, for a subframe that has its own voicing bit
     */
    private static Model interpolate(Model previous, Model next, boolean voiced)
    {
        double energy = Math.sqrt(previous.energy() * next.energy());

        if(voiced && previous.voiced() && next.voiced())
        {
            return new Model((previous.pitch() + next.pitch()) / 2.0, true, energy);
        }
        else if(voiced && previous.voiced())
        {
            return new Model(previous.pitch(), true, energy);
        }
        else if(voiced && next.voiced())
        {
            return new Model(next.pitch(), true, energy);
        }

        return new Model(PITCH_MINIMUM, false, energy);
    }

    /**
     * Reads the 3200 mode LSPs, each sent as the difference in frequency from the one below it
     */
    private static double[] readDeltaLSP(BitReader reader)
    {
        double[] lsp = new double[LPC_ORDER];
        int frequency = 0;

        for(int x = 0; x < LPC_ORDER; x++)
        {
            frequency += getDeltaFrequency(x, reader.read(DELTA_LSP_BITS));
            lsp[x] = frequency * HERTZ_TO_RADIANS;
        }

        return lsp;
    }

    /**
     * Frequency difference in Hertz.  The scale is 25 to 800 Hz in 25 Hz steps, except the fourth through sixth LSPs,
     * which change to 50 Hz steps above 200 Hz to reach 1400 Hz.
     */
    private static int getDeltaFrequency(int lsp, int index)
    {
        if(lsp >= 3 && lsp <= 5 && index >= 8)
        {
            return 250 + (index - 8) * 50;
        }

        return 25 + index * 25;
    }

    /**
     * Reads the 1600 mode LSPs, and corrects their order and separation to keep the predictor stable
     */
    private static double[] readScalarLSP(BitReader reader)
    {
        double[] lsp = new double[LPC_ORDER];

        for(int x = 0; x < LPC_ORDER; x++)
        {
            lsp[x] = (LSP_FIRST[x] + reader.read(LSP_BITS[x]) * LSP_STEP[x]) * HERTZ_TO_RADIANS;
        }

        //Swap and spread any out of order pairs, starting over after each.  Bounded in case of a corrupt frame.
        int swaps = 0;

        for(int x = 1; x < LPC_ORDER && swaps < 100; x++)
        {
            if(lsp[x] < lsp[x - 1])
            {
                double swap = lsp[x - 1];
                lsp[x - 1] = lsp[x] - 0.1;
                lsp[x] = swap + 0.1;
                x = 0;
                swaps++;
            }
        }

        for(int x = 1; x < LPC_ORDER; x++)
        {
            double minimum = (x < 4 ? LSP_SEPARATION_LOW : LSP_SEPARATION_HIGH) * HERTZ_TO_RADIANS;

            if(lsp[x] - lsp[x - 1] < minimum)
            {
                lsp[x] = lsp[x - 1] + minimum;
            }
        }

        return lsp;
    }

    /**
     * Converts line spectral pairs to linear predictor coefficients: the mean of the symmetric and antisymmetric
     * polynomials, whose roots are the even and odd LSPs.
     * @param lsp in radians
     * @return coefficients, where the first is 1.0
     */
    static double[] toPredictor(double[] lsp)
    {
        double[] symmetric = {1.0, 1.0};
        double[] antisymmetric = {1.0, -1.0};

        for(int x = 0; x < LPC_ORDER; x += 2)
        {
            symmetric = multiply(symmetric, lsp[x]);
            antisymmetric = multiply(antisymmetric, lsp[x + 1]);
        }

        double[] predictor = new double[LPC_ORDER + 1];

        for(int x = 0; x <= LPC_ORDER; x++)
        {
            predictor[x] = (symmetric[x] + antisymmetric[x]) / 2.0;
        }

        return predictor;
    }

    /**
     * Multiplies the polynomial by the second order section with a conjugate root pair at the frequency
     */
    private static double[] multiply(double[] polynomial, double frequency)
    {
        double middle = -2.0 * Math.cos(frequency);
        double[] product = new double[polynomial.length + 2];

        for(int x = 0; x < polynomial.length; x++)
        {
            product[x] += polynomial[x];
            product[x + 1] += polynomial[x] * middle;
            product[x + 2] += polynomial[x];
        }

        return product;
    }

    /**
     * Synthesizes a subframe
     * @param model of the speech
     * @param predictor linear predictor coefficients of the spectral envelope
     * @param audio to receive the samples
     * @param offset of the first sample
     */
    private void synthesize(Model model, double[] predictor, float[] audio, int offset)
    {
        //Spectrum of the predictor, which is the inverse of the envelope, and the postfiltered power envelope
        double[] real = new double[SPECTRUM_BINS + 1];
        double[] imaginary = new double[SPECTRUM_BINS + 1];
        double[] power = new double[SPECTRUM_BINS];
        double before = 1E-4;
        double after = 1E-4;

        for(int bin = 0; bin <= SPECTRUM_BINS; bin++)
        {
            double weightedReal = 0;
            double weightedImaginary = 0;
            double gamma = 1.0;

            for(int x = 0; x <= LPC_ORDER; x++)
            {
                double re = predictor[x] * cosine(bin * x);
                double im = -predictor[x] * sine(bin * x);
                real[bin] += re;
                imaginary[bin] += im;
                weightedReal += re * gamma;
                weightedImaginary += im * gamma;
                gamma *= POSTFILTER_GAMMA;
            }

            if(bin < SPECTRUM_BINS)
            {
                double envelope = 1.0 / (real[bin] * real[bin] + imaginary[bin] * imaginary[bin] + 1E-6);
                double weighting = weightedReal * weightedReal + weightedImaginary * weightedImaginary;
                power[bin] = envelope * Math.pow(weighting * envelope, POSTFILTER_BETA);
                before += envelope;
                after += power[bin];
            }
        }

        //The postfilter doesn't change the energy, apart from the bass boost
        double gain = before / after * model.energy();

        for(int bin = 0; bin < SPECTRUM_BINS; bin++)
        {
            power[bin] *= bin < BASS_BOOST_BINS ? gain * BASS_BOOST : gain;
        }

        //Harmonic amplitudes: the energy in the band around each harmonic
        double pitch = model.pitch();
        int harmonics = (int)(Math.PI / pitch);
        double[] amplitudes = new double[harmonics + 1];
        double energy = 1E-12;

        for(int harmonic = 1; harmonic <= harmonics; harmonic++)
        {
            int start = (int)((harmonic - 0.5) * pitch * RADIANS_TO_BINS + 0.5);
            int end = Math.min((int)((harmonic + 0.5) * pitch * RADIANS_TO_BINS + 0.5), SPECTRUM_BINS);
            double sum = 0;

            for(int bin = start; bin < end; bin++)
            {
                sum += power[bin];
            }

            amplitudes[harmonic] = Math.sqrt(sum);
        }

        if(pitch < LOW_PITCH)
        {
            amplitudes[1] *= LOW_PITCH_GAIN;
        }

        for(int harmonic = 1; harmonic <= harmonics; harmonic++)
        {
            energy += amplitudes[harmonic] * amplitudes[harmonic];
        }

        //Track the background noise level during quiet, unvoiced speech
        double level = 10.0 * Math.log10(energy / harmonics);

        if(level < BACKGROUND_THRESHOLD_DB && !model.voiced())
        {
            mBackgroundEstimate += (level - mBackgroundEstimate) * BACKGROUND_BETA;
        }

        double backgroundAmplitude = Math.pow(10.0, (mBackgroundEstimate + BACKGROUND_MARGIN_DB) / 20.0);

        //Harmonic phases: voiced harmonics follow the pitch pulses and unvoiced harmonics are random
        mExcitationPhase = (mExcitationPhase + pitch * SUBFRAME_SAMPLES) % (2.0 * Math.PI);
        double[] harmonicReal = new double[harmonics + 1];
        double[] harmonicImaginary = new double[harmonics + 1];
        int[] bins = new int[harmonics + 1];

        for(int harmonic = 1; harmonic <= harmonics; harmonic++)
        {
            int bin = Math.min((int)(harmonic * pitch * RADIANS_TO_BINS + 0.5), SPECTRUM_BINS);
            double envelopePhase = -Math.atan2(imaginary[bin], real[bin]);
            double phase;

            if(!model.voiced())
            {
                phase = mRandom.nextDouble() * 2.0 * Math.PI + envelopePhase;
            }
            else if(amplitudes[harmonic] < backgroundAmplitude)
            {
                phase = mRandom.nextDouble() * 2.0 * Math.PI;
            }
            else
            {
                phase = harmonic * mExcitationPhase + envelopePhase;
            }

            bins[harmonic] = Math.min(bin, SPECTRUM_BINS - 1);
            harmonicReal[harmonic] = 2.0 * amplitudes[harmonic] * Math.cos(phase);
            harmonicImaginary[harmonic] = 2.0 * amplitudes[harmonic] * Math.sin(phase);
        }

        //The subframe's harmonics are centered on its final sample: they ramp up over this subframe, as the previous
        //subframe's harmonics ramp down, and ramp down over the next subframe.
        double[] samples = new double[SUBFRAME_SAMPLES];
        double maximum = 0;

        for(int x = 0; x < SUBFRAME_SAMPLES; x++)
        {
            double ramp = (double)x / SUBFRAME_SAMPLES;
            samples[x] = mOverlap[x] + ramp * sum(bins, harmonicReal, harmonicImaginary, x - SUBFRAME_SAMPLES + 1);
            mOverlap[x] = (1.0 - ramp) * sum(bins, harmonicReal, harmonicImaginary, x + 1);
            maximum = Math.max(maximum, samples[x]);
        }

        //Strongly attenuate excessive levels, which bit errors in the energy can cause
        double limiter = maximum > PEAK_LIMIT ? Math.pow(PEAK_LIMIT / maximum, 2.0) : 1.0;

        for(int x = 0; x < SUBFRAME_SAMPLES; x++)
        {
            audio[offset + x] = (float)(Math.clamp(samples[x] * limiter, -MAXIMUM_SAMPLE, MAXIMUM_SAMPLE) / 32768.0);
        }
    }

    /**
     * Sums the harmonics at a time in samples relative to the center of the subframe's synthesis window
     */
    private static double sum(int[] bins, double[] real, double[] imaginary, int time)
    {
        double sum = 0;

        for(int x = 1; x < bins.length; x++)
        {
            int angle = bins[x] * time;
            sum += real[x] * cosine(angle) - imaginary[x] * sine(angle);
        }

        return sum;
    }

    private static double cosine(int index)
    {
        return COSINE[index & (DFT_SIZE - 1)];
    }

    private static double sine(int index)
    {
        return COSINE[(index - DFT_SIZE / 4) & (DFT_SIZE - 1)];
    }

    /**
     * Reads the Gray coded fields of a frame, most significant bit first
     */
    private static class BitReader
    {
        private final byte[] mData;
        private int mPointer;

        private BitReader(byte[] data, int offset)
        {
            mData = data;
            mPointer = offset * 8;
        }

        private int read(int bits)
        {
            int value = 0;
            int previous = 0;

            for(int x = 0; x < bits; x++)
            {
                //Each natural bit is the exclusive or of the Gray bit and the natural bit above it
                previous ^= (mData[mPointer >> 3] >> (7 - (mPointer & 7))) & 1;
                value = (value << 1) | previous;
                mPointer++;
            }

            return value;
        }
    }
}
