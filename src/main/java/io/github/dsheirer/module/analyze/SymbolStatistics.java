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

import java.util.ArrayList;
import java.util.List;

/**
 * Statistics of a bauded signal measured at its symbol instants, once the baud rate is known.  The symbol timing
 * isn't recovered: each block is sampled at several timing phases across a symbol and the phase where the statistic
 * is strongest is used, which is where the symbols are.
 *
 * <ul>
 * <li>Differential phase coherence: the mean of d^M, where d is the unit phase change across one symbol, for M of 2, 4
 * and 8.  An M-ary differential PSK signal has M phase changes, so d^M is constant and its mean has a magnitude near
 * one, at an angle of 0, or of pi for a pi/M shifted constellation (e.g. pi/4 DQPSK).  The smallest M with a strong
 * coherence gives the PSK order.  A continuous phase FSK signal whose deviation is an odd multiple of baud/8, e.g. P25
 * C4FM, has the same phase changes as pi/4 DQPSK: the envelope tells them apart.</li>
 * <li>Symbol levels: the histogram of the instantaneous FM discriminator at the symbol centers.  An FSK signal holds
 * its frequency through the symbol, so the histogram has a clear peak at each level.  The outermost levels give the
 * deviation, their midpoint the carrier offset, and the spread of the samples around their nearest level the eye
 * opening.</li>
 * </ul>
 */
public class SymbolStatistics
{
    /**
     * Timing phases tried across a symbol
     */
    private static final int PHASES = 8;
    private static final int HISTOGRAM_BINS = 241;
    /**
     * Least symbols in a block for a measurement
     */
    private static final int MIN_SYMBOLS = 32;

    private final double mSampleRate;
    private final double mHistogramRange;
    private double mBaudRate;
    private final double[] mLevelHistogram = new double[HISTOGRAM_BINS];
    private double mCoherence2Sum;
    private double mCoherence4Sum;
    private double mCoherence8Sum;
    private double mAngle4I;
    private double mAngle4Q;
    private double mAngle8I;
    private double mAngle8Q;
    private int mBlocks;

    /**
     * Constructs an instance
     * @param sampleRate of the samples
     * @param histogramRange in Hertz, either side of zero, of the symbol level histogram
     */
    public SymbolStatistics(double sampleRate, double histogramRange)
    {
        mSampleRate = sampleRate;
        mHistogramRange = histogramRange;
    }

    /**
     * Sets the baud rate, restarting the statistics when it changes
     */
    public void setBaudRate(double baudRate)
    {
        if(baudRate != mBaudRate)
        {
            mBaudRate = baudRate;
            java.util.Arrays.fill(mLevelHistogram, 0.0);
            mCoherence2Sum = 0.0;
            mCoherence4Sum = 0.0;
            mCoherence8Sum = 0.0;
            mAngle4I = 0.0;
            mAngle4Q = 0.0;
            mAngle8I = 0.0;
            mAngle8Q = 0.0;
            mBlocks = 0;
        }
    }

    /**
     * Baud rate of the statistics, or 0 when it isn't known
     */
    public double getBaudRate()
    {
        return mBaudRate;
    }

    /**
     * Processes a block of filtered samples where the signal is on
     * @param i samples
     * @param q samples
     * @param frequency instantaneous FM discriminator of the samples in Hertz
     * @param onPower least power (magnitude squared) of a sample where the signal is on: symbols where it's off, e.g.
     * between TDMA bursts, are left out
     */
    public void process(float[] i, float[] q, float[] frequency, double onPower)
    {
        if(mBaudRate <= 0)
        {
            return;
        }

        double samplesPerSymbol = mSampleRate / mBaudRate;
        int size = i.length;
        int symbols = (int)((size - 2) / samplesPerSymbol) - 1;

        if(symbols < MIN_SYMBOLS)
        {
            return;
        }

        //Differential phase coherence, at the timing phase where it's strongest
        double best2 = 0.0;
        double best4 = 0.0;
        double best8 = 0.0;
        double best4I = 0.0;
        double best4Q = 0.0;
        double best8I = 0.0;
        double best8Q = 0.0;
        double bestSum = -1.0;

        //Symbol level samples at the timing phase where the discriminator has the most power: the symbol centers
        int bestLevelPhase = 0;
        double bestLevelPower = -1.0;

        for(int phase = 0; phase < PHASES; phase++)
        {
            double offset = phase * samplesPerSymbol / PHASES;
            double previousI = interpolate(i, offset);
            double previousQ = interpolate(q, offset);
            double sum2I = 0.0, sum2Q = 0.0, sum4I = 0.0, sum4Q = 0.0, sum8I = 0.0, sum8Q = 0.0;
            double levelPower = 0.0;
            int count = 0;

            for(int symbol = 1; symbol < symbols; symbol++)
            {
                double position = offset + symbol * samplesPerSymbol;
                double currentI = interpolate(i, position);
                double currentQ = interpolate(q, position);
                boolean on = currentI * currentI + currentQ * currentQ >= onPower &&
                    previousI * previousI + previousQ * previousQ >= onPower;

                //d = current * conj(previous), as a unit vector
                double dI = currentI * previousI + currentQ * previousQ;
                double dQ = currentQ * previousI - currentI * previousQ;
                double magnitude = Math.sqrt(dI * dI + dQ * dQ);
                previousI = currentI;
                previousQ = currentQ;

                if(!on)
                {
                    continue;
                }

                double f = interpolate(frequency, position);
                levelPower += f * f;

                if(magnitude <= 0)
                {
                    continue;
                }

                dI /= magnitude;
                dQ /= magnitude;
                double d2I = dI * dI - dQ * dQ;
                double d2Q = 2.0 * dI * dQ;
                double d4I = d2I * d2I - d2Q * d2Q;
                double d4Q = 2.0 * d2I * d2Q;
                sum2I += d2I;
                sum2Q += d2Q;
                sum4I += d4I;
                sum4Q += d4Q;
                sum8I += d4I * d4I - d4Q * d4Q;
                sum8Q += 2.0 * d4I * d4Q;
                count++;
            }

            if(levelPower > bestLevelPower)
            {
                bestLevelPower = levelPower;
                bestLevelPhase = phase;
            }

            if(count == 0)
            {
                continue;
            }

            double c2 = Math.sqrt(sum2I * sum2I + sum2Q * sum2Q) / count;
            double c4 = Math.sqrt(sum4I * sum4I + sum4Q * sum4Q) / count;
            double c8 = Math.sqrt(sum8I * sum8I + sum8Q * sum8Q) / count;

            if(c2 + c4 + c8 > bestSum)
            {
                bestSum = c2 + c4 + c8;
                best2 = c2;
                best4 = c4;
                best8 = c8;
                best4I = sum4I / count;
                best4Q = sum4Q / count;
                best8I = sum8I / count;
                best8Q = sum8Q / count;
            }
        }

        if(bestSum < 0)
        {
            return;
        }

        mCoherence2Sum += best2;
        mCoherence4Sum += best4;
        mCoherence8Sum += best8;
        mAngle4I += best4I;
        mAngle4Q += best4Q;
        mAngle8I += best8I;
        mAngle8Q += best8Q;
        mBlocks++;

        double offset = bestLevelPhase * samplesPerSymbol / PHASES;

        for(int symbol = 0; symbol < symbols; symbol++)
        {
            double position = offset + symbol * samplesPerSymbol;
            double sampleI = interpolate(i, position);
            double sampleQ = interpolate(q, position);

            if(sampleI * sampleI + sampleQ * sampleQ < onPower)
            {
                continue;
            }

            double f = interpolate(frequency, position);
            int bin = (int)Math.round((f / mHistogramRange + 1.0) / 2.0 * (HISTOGRAM_BINS - 1));

            if(bin >= 0 && bin < HISTOGRAM_BINS)
            {
                mLevelHistogram[bin]++;
            }
        }
    }

    /**
     * Linear interpolation of the array at a fractional index
     */
    private static double interpolate(float[] values, double position)
    {
        int index = (int)position;

        if(index >= values.length - 1)
        {
            return values[values.length - 1];
        }

        double fraction = position - index;
        return values[index] + (values[index + 1] - values[index]) * fraction;
    }

    /**
     * Indicates if there are measurements
     */
    public boolean hasMeasurements()
    {
        return mBlocks > 0;
    }

    /**
     * Mean coherence of d^2, at the best timing phase of each block
     */
    public double getCoherence2()
    {
        return mBlocks > 0 ? mCoherence2Sum / mBlocks : 0.0;
    }

    /**
     * Mean coherence of d^4
     */
    public double getCoherence4()
    {
        return mBlocks > 0 ? mCoherence4Sum / mBlocks : 0.0;
    }

    /**
     * Mean coherence of d^8
     */
    public double getCoherence8()
    {
        return mBlocks > 0 ? mCoherence8Sum / mBlocks : 0.0;
    }

    /**
     * Indicates if the d^4 coherence is at an angle near pi: a pi/4 shifted constellation (or FSK with phase changes of
     * odd multiples of pi/4)
     */
    public boolean isShifted4()
    {
        return Math.abs(Math.atan2(mAngle4Q, mAngle4I)) > Math.PI / 2.0;
    }

    /**
     * Indicates if the d^8 coherence is at an angle near pi: a pi/8 shifted constellation
     */
    public boolean isShifted8()
    {
        return Math.abs(Math.atan2(mAngle8Q, mAngle8I)) > Math.PI / 2.0;
    }

    /**
     * Symbol levels: the levels of the symbol center histogram
     */
    public Levels getLevels()
    {
        return Levels.find(mLevelHistogram, mHistogramRange);
    }

    /**
     * Symbol levels found in the histogram of symbol center frequencies
     * @param hertz of each level, lowest first
     * @param clarity of the levels, 0 to 1: how far the histogram dips between the levels, relative to their peaks
     * @param eyeOpening 0 to 1: one minus the RMS distance of the samples from their nearest level, relative to half
     * the spacing between the levels
     */
    public record Levels(double[] hertz, double clarity, double eyeOpening)
    {
        public static final Levels NONE = new Levels(new double[0], 0.0, 0.0);

        /**
         * Number of levels
         */
        public int count()
        {
            return hertz.length;
        }

        /**
         * Deviation of the outermost levels from their midpoint, in Hertz
         */
        public double deviation()
        {
            return hertz.length >= 2 ? (hertz[hertz.length - 1] - hertz[0]) / 2.0 : 0.0;
        }

        /**
         * Midpoint of the outermost levels, in Hertz: the carrier's offset from the center for a symmetric FSK signal
         */
        public double center()
        {
            return hertz.length >= 2 ? (hertz[hertz.length - 1] + hertz[0]) / 2.0 : 0.0;
        }

        /**
         * Finds the levels in a histogram: local maxima of the smoothed histogram that are at least 20% of the largest,
         * with a dip of at least 15% between neighboring levels.
         */
        static Levels find(double[] histogram, double range)
        {
            int length = histogram.length;
            double[] smoothed = new double[length];
            double total = 0.0;

            for(int x = 0; x < length; x++)
            {
                double sum = 0.0;
                int count = 0;

                for(int y = Math.max(0, x - 3); y <= Math.min(length - 1, x + 3); y++)
                {
                    sum += histogram[y];
                    count++;
                }

                smoothed[x] = sum / count;
                total += histogram[x];
            }

            double max = 0.0;

            for(double value: smoothed)
            {
                max = Math.max(max, value);
            }

            //Too few symbols for a histogram
            if(max <= 0 || total < 500)
            {
                return NONE;
            }

            List<Integer> peaks = new ArrayList<>();
            List<Double> dips = new ArrayList<>();

            for(int x = 1; x < length - 1; x++)
            {
                if(smoothed[x] >= max * 0.2 && smoothed[x] >= smoothed[x - 1] && smoothed[x] > smoothed[x + 1])
                {
                    if(!peaks.isEmpty())
                    {
                        int previous = peaks.get(peaks.size() - 1);
                        double dip = Double.MAX_VALUE;

                        for(int y = previous; y <= x; y++)
                        {
                            dip = Math.min(dip, smoothed[y]);
                        }

                        double ratio = dip / Math.min(smoothed[previous], smoothed[x]);

                        if(ratio > 0.85)
                        {
                            //No real dip between them: keep the larger
                            if(smoothed[x] > smoothed[previous])
                            {
                                peaks.set(peaks.size() - 1, x);
                            }

                            continue;
                        }

                        dips.add(ratio);
                    }

                    peaks.add(x);
                }
            }

            if(peaks.size() < 2)
            {
                return new Levels(peaks.stream().mapToDouble(bin -> hertz(bin, length, range)).toArray(), 0.0, 0.0);
            }

            double worstDip = 0.0;

            for(double dip: dips)
            {
                worstDip = Math.max(worstDip, dip);
            }

            double[] hertz = peaks.stream().mapToDouble(bin -> hertz(bin, length, range)).toArray();

            //Eye opening: RMS distance of the samples between the outer levels from their nearest level
            double spacing = (hertz[hertz.length - 1] - hertz[0]) / (hertz.length - 1);
            double squares = 0.0;
            double count = 0.0;

            for(int x = 0; x < length; x++)
            {
                double f = hertz(x, length, range);
                double nearest = Double.MAX_VALUE;

                for(double level: hertz)
                {
                    nearest = Math.min(nearest, Math.abs(f - level));
                }

                if(nearest <= spacing)
                {
                    squares += histogram[x] * nearest * nearest;
                    count += histogram[x];
                }
            }

            double rms = count > 0 ? Math.sqrt(squares / count) : spacing;
            double eye = Math.max(0.0, 1.0 - rms / (spacing / 2.0));
            return new Levels(hertz, 1.0 - worstDip, eye);
        }

        private static double hertz(int bin, int length, double range)
        {
            return (bin / (double)(length - 1) * 2.0 - 1.0) * range;
        }
    }
}
