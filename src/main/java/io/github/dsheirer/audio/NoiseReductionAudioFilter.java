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
package io.github.dsheirer.audio;

import java.util.Arrays;
import java.util.Random;

/**
 * Hiss reduction for 8 kHz FM voice audio.
 *
 * The audio is band limited to 250-3400 Hz and de-emphasized, then a short-time Fourier transform (512 samples, 75%
 * overlap) applies a decision-directed Wiener gain to each frequency bin.  The noise profile is fixed: the spectrum
 * of strong FM-like hiss (white noise above 1 kHz at 0.45 RMS, the level of ALC audio), so the reduction is the same
 * from the first syllable of every call.  The gain never drops below -15 dB, which keeps the remaining hiss smooth
 * instead of turning it into chirping "musical noise".
 *
 * Adds 64 ms of delay.  Call reset() when the audio stops so that the end of one transmission doesn't play at the
 * start of the next.
 */
public class NoiseReductionAudioFilter extends AbstractAudioFilter
{
    static final int SAMPLE_RATE = 8000;
    static final int FFT_SIZE = 512;
    static final int HOP = FFT_SIZE / 4;
    private static final int BINS = FFT_SIZE / 2 + 1;
    private static final double OVERSUBTRACTION = 1.5;
    private static final double SMOOTHING = 0.98;
    private static final double GAIN_FLOOR = Math.pow(10, -15 / 20.0);
    private static final double MAKEUP_GAIN = 2.5;
    private static final double LIMIT = 0.8;
    static final double HISS_RMS = 0.45;
    private static final double DEEMPHASIS = Math.exp(-1.0 / (SAMPLE_RATE * 530e-6));
    //Butterworth band-pass 250-3400 Hz, 4th order, as second order sections {b0, b1, b2, a1, a2}
    private static final double[][] BAND_PASS = {
        {0.4098135692843445, 0.819627138568689, 0.4098135692843445, 1.2322896435306505, 0.39692339871490684},
        {1.0, -2.0, 1.0, -1.650836692280452, 0.6860022514539261},
        {1.0, 2.0, 1.0, 1.5238306655492786, 0.7127945090019444},
        {1.0, -2.0, 1.0, -1.8291956419397795, 0.8654996106601189}};
    //Butterworth high-pass 1 kHz, 2nd order, shapes the white noise for the hiss profile
    private static final double[] HISS_HIGH_PASS = {0.5690355937288492, -1.1380711874576983, 0.5690355937288492,
        -0.9428090415820631, 0.3333333333333332};
    private static final double[] WINDOW = new double[FFT_SIZE];
    //Sum of the squared windows that overlap each sample
    private static final double WINDOW_GAIN = 1.5;
    private static final double[] NOISE;

    static
    {
        for(int x = 0; x < FFT_SIZE; x++)
        {
            WINDOW[x] = 0.5 - 0.5 * Math.cos(2 * Math.PI * x / FFT_SIZE);
        }

        NOISE = hissProfile();
    }

    private final double[][] mBandPassState = new double[BAND_PASS.length * 2][2];
    private double mDeemphasis;
    private final double[] mInput = new double[FFT_SIZE];
    private int mInputCount;
    private final double[] mOverlap = new double[FFT_SIZE];
    private final double[] mRe = new double[FFT_SIZE];
    private final double[] mIm = new double[FFT_SIZE];
    private final double[] mGain = new double[BINS];
    private final double[] mSmoothed = new double[BINS];
    private final double[] mPreviousGain = new double[BINS];
    private final double[] mPreviousPosterior = new double[BINS];
    private float[] mOutput = new float[FFT_SIZE * 2];
    private int mOutputStart;
    private int mOutputCount;

    public NoiseReductionAudioFilter()
    {
        reset();
    }

    @Override
    public void reset()
    {
        for(double[] state : mBandPassState)
        {
            Arrays.fill(state, 0);
        }

        mDeemphasis = 0;
        Arrays.fill(mInput, 0);
        mInputCount = 0;
        Arrays.fill(mOverlap, 0);
        Arrays.fill(mPreviousGain, 1);
        Arrays.fill(mPreviousPosterior, 1);
        //Primed with silence for the delay, so each buffer in returns a buffer of the same length
        mOutputStart = 0;
        mOutputCount = FFT_SIZE;
        Arrays.fill(mOutput, 0);
    }

    @Override
    public float[] filter(float[] audio)
    {
        for(float sample : audio)
        {
            double value = Float.isFinite(sample) ? sample : 0;

            for(int x = 0; x < mBandPassState.length; x++)
            {
                value = biquad(BAND_PASS[x % BAND_PASS.length], mBandPassState[x], value);
            }

            mDeemphasis = (1 - DEEMPHASIS) * value + DEEMPHASIS * mDeemphasis;
            System.arraycopy(mInput, 1, mInput, 0, FFT_SIZE - 1);
            mInput[FFT_SIZE - 1] = mDeemphasis;

            if(++mInputCount == HOP)
            {
                mInputCount = 0;
                processFrame();
            }
        }

        float[] output = new float[audio.length];

        for(int x = 0; x < output.length; x++)
        {
            output[x] = mOutput[mOutputStart];
            mOutputStart = (mOutputStart + 1) % mOutput.length;
            mOutputCount--;
        }

        return output;
    }

    private void processFrame()
    {
        for(int x = 0; x < FFT_SIZE; x++)
        {
            mRe[x] = mInput[x] * WINDOW[x];
            mIm[x] = 0;
        }

        fft(mRe, mIm, false);

        for(int bin = 0; bin < BINS; bin++)
        {
            double power = mRe[bin] * mRe[bin] + mIm[bin] * mIm[bin];
            double posterior = power / (OVERSUBTRACTION * NOISE[bin] + 1e-20);
            double prior = SMOOTHING * mPreviousGain[bin] * mPreviousGain[bin] * mPreviousPosterior[bin] +
                (1 - SMOOTHING) * Math.max(posterior - 1, 0);
            mGain[bin] = prior / (1 + prior);
            mPreviousGain[bin] = mGain[bin];
            mPreviousPosterior[bin] = posterior;
        }

        for(int bin = 0; bin < BINS; bin++)
        {
            double below = mGain[Math.max(bin - 1, 0)];
            double above = mGain[Math.min(bin + 1, BINS - 1)];
            mSmoothed[bin] = Math.max((below + mGain[bin] + above) / 3, GAIN_FLOOR);
        }

        for(int bin = 0; bin < FFT_SIZE; bin++)
        {
            double gain = mSmoothed[bin < BINS ? bin : FFT_SIZE - bin];
            mRe[bin] *= gain;
            mIm[bin] *= gain;
        }

        fft(mRe, mIm, true);

        for(int x = 0; x < FFT_SIZE; x++)
        {
            mOverlap[x] += mRe[x] * WINDOW[x] / WINDOW_GAIN;
        }

        if(mOutputCount + HOP > mOutput.length)
        {
            float[] larger = new float[mOutput.length * 2];

            for(int x = 0; x < mOutputCount; x++)
            {
                larger[x] = mOutput[(mOutputStart + x) % mOutput.length];
            }

            mOutput = larger;
            mOutputStart = 0;
        }

        for(int x = 0; x < HOP; x++)
        {
            int index = (mOutputStart + mOutputCount) % mOutput.length;
            mOutput[index] = limit(mOverlap[x] * MAKEUP_GAIN);
            mOutputCount++;
        }

        System.arraycopy(mOverlap, HOP, mOverlap, 0, FFT_SIZE - HOP);
        Arrays.fill(mOverlap, FFT_SIZE - HOP, FFT_SIZE, 0);
    }

    /**
     * Soft limiter so that the makeup gain can't clip loud audio.
     */
    private static float limit(double value)
    {
        double magnitude = Math.abs(value);

        if(magnitude <= LIMIT)
        {
            return (float)value;
        }

        double limited = LIMIT + (1 - LIMIT) * Math.tanh((magnitude - LIMIT) / (1 - LIMIT));
        return (float)Math.copySign(limited, value);
    }

    private static double biquad(double[] c, double[] state, double x)
    {
        double y = c[0] * x + state[0];
        state[0] = c[1] * x - c[3] * y + state[1];
        state[1] = c[2] * x - c[4] * y;
        return y;
    }

    /**
     * Noise profile: per-bin median power of the quietest 20% of frames of shaped white noise, band limited and
     * de-emphasized like the audio.
     */
    private static double[] hissProfile()
    {
        Random random = new Random(7);
        int length = SAMPLE_RATE * 20;
        double[] hiss = new double[length];
        double[] state = new double[2];
        double sum = 0;

        for(int x = 0; x < length; x++)
        {
            hiss[x] = biquad(HISS_HIGH_PASS, state, random.nextGaussian());
            sum += hiss[x] * hiss[x];
        }

        double scale = HISS_RMS / Math.sqrt(sum / length);
        double[][] bandPassState = new double[BAND_PASS.length * 2][2];
        double deemphasis = 0;

        for(int x = 0; x < length; x++)
        {
            double value = hiss[x] * scale;

            for(int s = 0; s < bandPassState.length; s++)
            {
                value = biquad(BAND_PASS[s % BAND_PASS.length], bandPassState[s], value);
            }

            deemphasis = (1 - DEEMPHASIS) * value + DEEMPHASIS * deemphasis;
            hiss[x] = deemphasis;
        }

        int frames = (length - FFT_SIZE) / HOP;
        double[][] power = new double[frames][BINS];
        double[] framePower = new double[frames];
        double[] re = new double[FFT_SIZE];
        double[] im = new double[FFT_SIZE];

        for(int frame = 0; frame < frames; frame++)
        {
            for(int x = 0; x < FFT_SIZE; x++)
            {
                re[x] = hiss[frame * HOP + x] * WINDOW[x];
                im[x] = 0;
            }

            fft(re, im, false);

            for(int bin = 0; bin < BINS; bin++)
            {
                power[frame][bin] = re[bin] * re[bin] + im[bin] * im[bin];
                framePower[frame] += power[frame][bin];
            }
        }

        double[] sortedFramePower = framePower.clone();
        Arrays.sort(sortedFramePower);
        double quiet = sortedFramePower[(int)(frames * 0.2)];
        double[] profile = new double[BINS];
        double[] values = new double[frames];

        for(int bin = 0; bin < BINS; bin++)
        {
            int count = 0;

            for(int frame = 0; frame < frames; frame++)
            {
                if(framePower[frame] <= quiet)
                {
                    values[count++] = power[frame][bin];
                }
            }

            double[] quietValues = Arrays.copyOf(values, count);
            Arrays.sort(quietValues);
            profile[bin] = count % 2 == 1 ? quietValues[count / 2] :
                (quietValues[count / 2 - 1] + quietValues[count / 2]) / 2;
        }

        return profile;
    }

    /**
     * In-place radix-2 complex FFT.  The inverse is scaled by 1/N.
     */
    static void fft(double[] re, double[] im, boolean inverse)
    {
        int n = re.length;

        for(int i = 1, j = 0; i < n; i++)
        {
            int bit = n >> 1;

            for(; (j & bit) != 0; bit >>= 1)
            {
                j ^= bit;
            }

            j ^= bit;

            if(i < j)
            {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }

        for(int length = 2; length <= n; length <<= 1)
        {
            double angle = 2 * Math.PI / length * (inverse ? 1 : -1);
            double wRe = Math.cos(angle);
            double wIm = Math.sin(angle);

            for(int i = 0; i < n; i += length)
            {
                double uRe = 1;
                double uIm = 0;

                for(int k = 0; k < length / 2; k++)
                {
                    int a = i + k;
                    int b = a + length / 2;
                    double tRe = re[b] * uRe - im[b] * uIm;
                    double tIm = re[b] * uIm + im[b] * uRe;
                    re[b] = re[a] - tRe;
                    im[b] = im[a] - tIm;
                    re[a] += tRe;
                    im[a] += tIm;
                    double next = uRe * wRe - uIm * wIm;
                    uIm = uRe * wIm + uIm * wRe;
                    uRe = next;
                }
            }
        }

        if(inverse)
        {
            for(int i = 0; i < n; i++)
            {
                re[i] /= n;
                im[i] /= n;
            }
        }
    }
}
