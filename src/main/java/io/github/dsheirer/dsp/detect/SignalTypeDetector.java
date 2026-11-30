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
package io.github.dsheirer.dsp.detect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Recognises a digital voice signal in a channel's complex baseband from the frame synchronization
 * pattern that each protocol repeats: P25 Phase 1, DMR and NXDN (9600 and 4800 bps).  Used by hover listening to
 * choose a decoder for a signal that has no Radio Reference listing.
 *
 * The samples are FM demodulated and sampled at every tenth of a symbol.  At each of the ten timings the symbols are
 * correlated with each protocol's pattern, and a correlation above the threshold is a match.  Matches alone aren't
 * enough: noise produces one now and then, the 10 symbol NXDN pattern most often.  A protocol is recognised when its
 * matches are spaced by whole frames of that protocol: three matches, each a whole number of frames from the first.
 *
 * Measured on baseband recordings (matches per second): NXDN 9600 12.5 to 25, DMR sites and repeaters 19 to 33, P25
 * voice 5.5, and 0 for analog FM and for steady carriers.
 */
public class SignalTypeDetector
{
    public enum SignalType
    {
        P25_PHASE1("P25 Phase 1"),
        DMR("DMR"),
        NXDN_9600("NXDN 9600"),
        NXDN_4800("NXDN 4800");

        private final String mLabel;

        SignalType(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    private static final int SAMPLES_PER_SYMBOL = 10;
    /**
     * Seconds of signal examined at a time, and how often
     */
    static final double WINDOW_SECONDS = 1.0;
    static final double EVALUATE_SECONDS = 0.25;
    static final double FILTER_CUTOFF_HERTZ = 5500;
    private static final double LONG_PATTERN_THRESHOLD = 0.90;
    private static final double SHORT_PATTERN_THRESHOLD = 0.97;
    /**
     * Matches that have to be whole frames apart.  Three, so that a stray burst or two from another user of the
     * frequency doesn't count: a transmission gives three within about half a second (P25 voice, the slowest, has a
     * pattern every 180 ms).
     */
    static final int REQUIRED_MATCHES = 3;

    //Frame synchronization patterns as dibit symbols: 01 = +3, 00 = +1, 10 = -1, 11 = -3
    private static final float[] P25_SYNC = symbols(0x5575F5FF77FFL, 48);
    //DMR base station voice.  Base station data is its inverse, and both polarities are matched.
    private static final float[] DMR_BASE_SYNC = symbols(0x755FD7DF75F7L, 48);
    private static final float[] DMR_MOBILE_VOICE_SYNC = symbols(0x7F7D5DD57DFDL, 48);
    private static final float[] DMR_MOBILE_DATA_SYNC = symbols(0xD5D7F77FD757L, 48);
    private static final float[] NXDN_SYNC = symbols(0xCDF59L, 20);

    //Frames are whole multiples of these symbol counts
    private static final int P25_FRAME_SYMBOLS = 36;
    private static final int DMR_FRAME_SYMBOLS = 144;
    private static final int NXDN_FRAME_SYMBOLS = 192;

    private double mSampleRate;
    private float[] mDemodulated = new float[0];
    private int mCount;
    private int mSinceEvaluation;
    private float mPreviousI;
    private float mPreviousQ;
    private boolean mHasPrevious;
    //Low pass filter for the complex samples, so that noise beside the signal isn't demodulated with it
    private float[] mFilter = new float[0];
    private float[] mFilterI = new float[0];
    private float[] mFilterQ = new float[0];
    private int mFilterPointer;

    /**
     * Constructs an instance
     * @param sampleRate of the complex samples in Hertz
     */
    public SignalTypeDetector(double sampleRate)
    {
        setSampleRate(sampleRate);
    }

    /**
     * Sets the sample rate and discards the samples received so far
     */
    public void setSampleRate(double sampleRate)
    {
        mSampleRate = sampleRate;
        mDemodulated = new float[(int)Math.ceil(sampleRate * WINDOW_SECONDS)];
        mFilter = lowPass(sampleRate, FILTER_CUTOFF_HERTZ);
        mFilterI = new float[mFilter.length];
        mFilterQ = new float[mFilter.length];
        reset();
    }

    /**
     * Discards the samples received so far
     */
    public void reset()
    {
        mCount = 0;
        mSinceEvaluation = 0;
        mHasPrevious = false;
        mFilterPointer = 0;
        java.util.Arrays.fill(mFilterI, 0);
        java.util.Arrays.fill(mFilterQ, 0);
    }

    /**
     * Windowed sinc low pass filter taps for the sample rate
     */
    private static float[] lowPass(double sampleRate, double cutoff)
    {
        //About 2.5 ms long, odd
        int length = Math.max(15, (int)(sampleRate * 0.0025) | 1);
        float[] taps = new float[length];
        double normalized = 2.0 * cutoff / sampleRate;
        double sum = 0;

        for(int x = 0; x < length; x++)
        {
            double offset = x - (length - 1) / 2.0;
            double sinc = offset == 0 ? normalized : Math.sin(Math.PI * normalized * offset) / (Math.PI * offset);
            double window = 0.54 - 0.46 * Math.cos(2.0 * Math.PI * x / (length - 1));
            taps[x] = (float)(sinc * window);
            sum += taps[x];
        }

        for(int x = 0; x < length; x++)
        {
            taps[x] /= (float)sum;
        }

        return taps;
    }

    /**
     * Processes complex samples.
     * @return the signal type when one is recognised in the last second of samples, otherwise null
     */
    public SignalType process(float[] i, float[] q)
    {
        SignalType detected = null;

        for(int x = 0; x < i.length; x++)
        {
            mFilterI[mFilterPointer] = i[x];
            mFilterQ[mFilterPointer] = q[x];
            mFilterPointer = (mFilterPointer + 1) % mFilter.length;
            float filteredI = 0, filteredQ = 0;

            for(int tap = 0, index = mFilterPointer; tap < mFilter.length; tap++)
            {
                filteredI += mFilter[tap] * mFilterI[index];
                filteredQ += mFilter[tap] * mFilterQ[index];
                index = index + 1 == mFilter.length ? 0 : index + 1;
            }

            if(mHasPrevious)
            {
                //Phase change from the previous sample: the instantaneous frequency
                float real = filteredI * mPreviousI + filteredQ * mPreviousQ;
                float imaginary = filteredQ * mPreviousI - filteredI * mPreviousQ;
                add((float)Math.atan2(imaginary, real));

                if(mSinceEvaluation >= mSampleRate * EVALUATE_SECONDS && mCount >= mSampleRate * EVALUATE_SECONDS * 2)
                {
                    mSinceEvaluation = 0;
                    SignalType type = evaluate();

                    if(type != null)
                    {
                        detected = type;
                    }
                }
            }

            mPreviousI = filteredI;
            mPreviousQ = filteredQ;
            mHasPrevious = true;
        }

        return detected;
    }

    private void add(float value)
    {
        if(mCount == mDemodulated.length)
        {
            //Keep the newest three quarters
            int discard = mDemodulated.length / 4;
            System.arraycopy(mDemodulated, discard, mDemodulated, 0, mCount - discard);
            mCount -= discard;
        }

        mDemodulated[mCount++] = value;
        mSinceEvaluation++;
    }

    /**
     * Looks for each protocol's pattern in the samples held
     */
    private SignalType evaluate()
    {
        float[] fast = resample(4800);
        List<Integer> dmr = matches(fast, DMR_BASE_SYNC, LONG_PATTERN_THRESHOLD);
        dmr.addAll(matches(fast, DMR_MOBILE_VOICE_SYNC, LONG_PATTERN_THRESHOLD));
        dmr.addAll(matches(fast, DMR_MOBILE_DATA_SYNC, LONG_PATTERN_THRESHOLD));

        //The protocol with the most matches in step wins.  A repeating DMR burst can resemble the P25 pattern in the
        //same place every burst, and DMR bursts are a whole number of P25 frame units apart, so one protocol's count
        //alone isn't enough.
        int[] counts = {
            aligned(dmr, DMR_FRAME_SYMBOLS),
            aligned(matches(fast, P25_SYNC, LONG_PATTERN_THRESHOLD), P25_FRAME_SYMBOLS),
            aligned(matches(fast, NXDN_SYNC, SHORT_PATTERN_THRESHOLD), NXDN_FRAME_SYMBOLS),
            aligned(matches(resample(2400), NXDN_SYNC, SHORT_PATTERN_THRESHOLD), NXDN_FRAME_SYMBOLS)};
        SignalType[] types = {SignalType.DMR, SignalType.P25_PHASE1, SignalType.NXDN_9600, SignalType.NXDN_4800};
        SignalType best = null;
        int bestCount = REQUIRED_MATCHES - 1;

        for(int x = 0; x < counts.length; x++)
        {
            if(counts[x] > bestCount)
            {
                bestCount = counts[x];
                best = types[x];
            }
        }

        return best;
    }

    /**
     * The demodulated samples at ten samples a symbol for the symbol rate, each the average of the half symbol
     * around it
     */
    private float[] resample(int symbolRate)
    {
        double step = mSampleRate / (symbolRate * (double)SAMPLES_PER_SYMBOL);
        int length = (int)((mCount - 1) / step);
        float[] resampled = new float[Math.max(length, 0)];
        int half = Math.max(1, (int)Math.round(mSampleRate / symbolRate / 4.0));

        //Running sum for the average
        double[] sums = new double[mCount + 1];

        for(int x = 0; x < mCount; x++)
        {
            sums[x + 1] = sums[x] + mDemodulated[x];
        }

        for(int x = 0; x < resampled.length; x++)
        {
            int center = (int)Math.round(x * step);
            int from = Math.max(0, center - half);
            int to = Math.min(mCount, center + half + 1);
            resampled[x] = (float)((sums[to] - sums[from]) / (to - from));
        }

        return resampled;
    }

    /**
     * Positions, in tenths of a symbol, where the symbols correlate with the pattern in either polarity, one for
     * each run of neighbouring positions
     */
    private static List<Integer> matches(float[] samples, float[] pattern, double threshold)
    {
        List<Integer> matches = new ArrayList<>();
        int length = pattern.length;
        int span = (length - 1) * SAMPLES_PER_SYMBOL;
        double best = 0;
        int bestPosition = -1;

        for(int start = 0; start + span < samples.length; start++)
        {
            double sum = 0, sumSquares = 0, product = 0;

            for(int k = 0; k < length; k++)
            {
                float sample = samples[start + k * SAMPLES_PER_SYMBOL];
                sum += sample;
                sumSquares += sample * sample;
                product += sample * pattern[k];
            }

            //The pattern has zero mean and unit length
            double variance = sumSquares - sum * sum / length;
            double correlation = variance > 1E-12 ? Math.abs(product) / Math.sqrt(variance) : 0;

            if(correlation >= threshold)
            {
                if(bestPosition >= 0 && start - bestPosition > SAMPLES_PER_SYMBOL)
                {
                    matches.add(bestPosition);
                    best = 0;
                    bestPosition = -1;
                }

                if(correlation > best)
                {
                    best = correlation;
                    bestPosition = start;
                }
            }
        }

        if(bestPosition >= 0)
        {
            matches.add(bestPosition);
        }

        return matches;
    }

    /**
     * Indicates if enough of the matches are whole frames apart
     * @param matches positions in tenths of a symbol
     * @param frameSymbols frames are whole multiples of this many symbols
     * @param required number of matches that have to line up
     */
    static boolean isRecognised(List<Integer> matches, int frameSymbols, int required)
    {
        return aligned(matches, frameSymbols) >= required;
    }

    /**
     * The largest number of matches that are each a whole number of frames after one of them, counting that one
     * @param matches positions in tenths of a symbol
     * @param frameSymbols frames are whole multiples of this many symbols
     */
    static int aligned(List<Integer> matches, int frameSymbols)
    {
        Collections.sort(matches);
        int most = matches.isEmpty() ? 0 : 1;

        for(int first = 0; first < matches.size(); first++)
        {
            int aligned = 1;

            for(int other = first + 1; other < matches.size(); other++)
            {
                double symbols = (matches.get(other) - matches.get(first)) / (double)SAMPLES_PER_SYMBOL;
                long whole = Math.round(symbols);

                if(whole > 0 && whole % frameSymbols == 0 && Math.abs(symbols - whole) <= 0.35)
                {
                    aligned++;
                }
            }

            most = Math.max(most, aligned);
        }

        return most;
    }

    /**
     * Dibit symbols of a pattern, with the mean removed and scaled to unit length
     */
    static float[] symbols(long value, int bits)
    {
        float[] symbols = new float[bits / 2];
        double sum = 0;

        for(int x = 0; x < symbols.length; x++)
        {
            int dibit = (int)((value >> (bits - 2 - 2 * x)) & 0x3);
            symbols[x] = switch(dibit)
            {
                case 1 -> 3;
                case 0 -> 1;
                case 2 -> -1;
                default -> -3;
            };
            sum += symbols[x];
        }

        double mean = sum / symbols.length;
        double energy = 0;

        for(int x = 0; x < symbols.length; x++)
        {
            symbols[x] -= (float)mean;
            energy += symbols[x] * symbols[x];
        }

        for(int x = 0; x < symbols.length; x++)
        {
            symbols[x] /= (float)Math.sqrt(energy);
        }

        return symbols;
    }
}
