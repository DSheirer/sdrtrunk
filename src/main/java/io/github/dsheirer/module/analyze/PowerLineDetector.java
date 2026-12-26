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
import io.github.dsheirer.dsp.window.WindowFactory;
import io.github.dsheirer.dsp.window.WindowType;
import java.util.Arrays;

/**
 * Finds the spectral lines that a PSK signal makes when it's raised to a power.
 *
 * Raising an M-PSK signal to the M-th power removes its modulation: every symbol's phase times M is a multiple of
 * 2 pi, so the signal collapses to a line at M times its carrier offset.  The lowest power with a line gives the PSK
 * order (2, 4 or 8), and the line's position gives the carrier offset to a fraction of a Hertz.  A signal with a
 * carrier has a line at the first power.  Signals whose phase alternates between two constellations each symbol, e.g.
 * pi/4 QPSK and MSK, make a pair of lines half the symbol rate either side of the center instead.  C4FM makes the same
 * pair as pi/4 QPSK, and offset QPSK makes the same single line as QPSK.  Each line also has sidebands at multiples of
 * the symbol rate.
 *
 * The samples are normalized to unit magnitude before they're raised to the power, so that the envelope of a
 * pulse-shaped signal and its fades don't spread the line, and the power spectra of the blocks are averaged.  A line
 * is a bin that stands above the median of the bins around it by a threshold that's set from the distribution of an
 * averaged noise bin, for an expected number of false lines in each search, and by at least 3 dB.  The lines of a
 * simulcast signal are spread across several bins by its transmitters' carriers, so lines are also searched with the
 * power summed across wider widths.
 *
 * A single line with its sidebands and a pair with the lines beyond it are both a comb of lines half the symbol rate
 * apart.  A single line's sidebands are even, while a pair's lines are the two strongest, and when the comb doesn't
 * clearly show either, the detection is ambiguous and a prior carrier offset decides.
 */
public class PowerLineDetector
{
    /**
     * Powers that the signal is raised to
     */
    public static final int[] POWERS = {1, 2, 4, 8};
    /**
     * Largest carrier offset in Hertz that's searched: the centerer's residual error
     */
    public static final double MAX_OFFSET_HZ = 1000.0;
    /**
     * Half width in bins of the neighborhood that a line is measured against, and of the line itself
     */
    private static final int NEIGHBORHOOD = 24;
    private static final int LINE_WIDTH = 2;
    /**
     * Widths in bins either side of a line's center that lines are searched at: a simulcast signal's transmitters, or
     * a drifting carrier, spread the line across bins, and more so in the higher powers
     */
    private static final int[] WIDTHS = {0, 2, 5, 10};
    /**
     * Least strength of a line (3 dB): the spectrum of a real signal isn't as smooth as noise's, so a long average
     * would otherwise find lines in its small ripples
     */
    private static final double MIN_STRENGTH = 2.0;
    /**
     * Difference in dB between the asymmetries of a single line and a pair reading of the same lines below which the
     * spectrum doesn't tell them apart
     */
    private static final double AMBIGUOUS_DB = 3.0;

    private final double mSampleRate;
    private final int mSize;
    private final ComplexFFT mFFT;
    private final float[] mWindow;
    private final float[] mI;
    private final float[] mQ;
    private final double[][] mSpectra;
    private final double mExpectedFalseLines;
    private double mExcludedHz = Double.NaN;
    private int mBlocks;

    //Last detection, which is reused until a block is added or the baud rate changes
    private Detection mDetection;
    private int mDetectionBlocks = -1;
    private double mDetectionBaudRate;

    /**
     * Constructs an instance
     * @param sampleRate of the samples
     * @param size of the blocks, a power of 2
     * @param expectedFalseLines in each search of a power's spectrum: sets the line threshold
     */
    public PowerLineDetector(double sampleRate, int size, double expectedFalseLines)
    {
        mSampleRate = sampleRate;
        mSize = size;
        mFFT = ComplexFFTFactory.getComplexFFT(size);
        mWindow = WindowFactory.getWindow(WindowType.HANN, size);
        mI = new float[size];
        mQ = new float[size];
        mSpectra = new double[POWERS.length][size];
        mExpectedFalseLines = expectedFalseLines;
    }

    /**
     * Excludes lines at a frequency, in every power: the original DC of a channel that was shifted to center the
     * signal, where a DC offset makes a line, and so does the quantization of a weak recorded signal, whose small
     * integer samples fall on angles that are multiples of pi/4.
     * @param hertz offset of the excluded frequency from the center, or NaN for none
     */
    public void setExcluded(double hertz)
    {
        mExcludedHz = hertz;
        mDetectionBlocks = -1;
    }

    /**
     * Number of blocks averaged
     */
    public int getBlocks()
    {
        return mBlocks;
    }

    /**
     * Adds a block of samples to the averaged spectra
     * @param i samples, at least the block size
     * @param q samples, at least the block size
     */
    public void process(float[] i, float[] q)
    {
        for(int p = 0; p < POWERS.length; p++)
        {
            int power = POWERS[p];

            for(int x = 0; x < mSize; x++)
            {
                double magnitude = Math.sqrt(i[x] * i[x] + q[x] * q[x]);
                double re = 0.0;
                double im = 0.0;

                if(magnitude > 0)
                {
                    re = i[x] / magnitude;
                    im = q[x] / magnitude;

                    for(int square = 1; square < power; square *= 2)
                    {
                        double squaredRe = re * re - im * im;
                        im = 2.0 * re * im;
                        re = squaredRe;
                    }
                }

                mI[x] = (float)(re * mWindow[x]);
                mQ[x] = (float)(im * mWindow[x]);
            }

            mFFT.forward(mI, mQ);
            double[] spectrum = mSpectra[p];

            for(int x = 0; x < mSize; x++)
            {
                spectrum[x] += (double)mI[x] * mI[x] + (double)mQ[x] * mQ[x];
            }
        }

        mBlocks++;
    }

    /**
     * Detects the lines in the averaged spectra
     * @param baudRate of the signal, or 0 when it isn't known: pairs are searched only with a baud rate
     * @return detection
     */
    public Detection detect(double baudRate)
    {
        if(mDetection == null || mDetectionBlocks != mBlocks || mDetectionBaudRate != baudRate)
        {
            mDetection = search(baudRate);
            mDetectionBlocks = mBlocks;
            mDetectionBaudRate = baudRate;
        }

        return mDetection;
    }

    private Detection search(double baudRate)
    {
        Line[] lines = new Line[POWERS.length];
        Line[] alternates = new Line[POWERS.length];
        double binHz = mSampleRate / mSize;

        if(mBlocks == 0)
        {
            return new Detection(lines, alternates, binHz);
        }

        int pairHalf = baudRate > 0 ? (int)Math.round(baudRate / 2.0 / binHz) : 0;

        for(int p = 0; p < POWERS.length; p++)
        {
            int power = POWERS[p];
            int range = Math.min(mSize / 4, (int)Math.ceil(power * MAX_OFFSET_HZ / binHz));
            Candidate single = null;
            Candidate pair = null;

            //The most significant line across the widths
            for(int width: WIDTHS)
            {
                //No pattern has a pair in the 8th power
                Candidate[] candidates = search(mSpectra[p], width, range, power < 8 ? pairHalf : 0,
                    Double.isNaN(mExcludedHz) ? Integer.MIN_VALUE : (int)Math.round(power * mExcludedHz / binHz));

                if(single == null || candidates[0].significance() > single.significance())
                {
                    single = candidates[0];
                }

                if(candidates[1] != null && (pair == null || candidates[1].significance() > pair.significance()))
                {
                    pair = candidates[1];
                }
            }

            Candidate chosen = single;
            Candidate alternate = null;
            boolean ambiguous = false;

            if(pair != null && pair.detected())
            {
                if(!single.detected())
                {
                    chosen = pair;
                }
                else if(single.memberOf(pair, pairHalf))
                {
                    //A single line's sidebands at the symbol rate are even, while one of a pair's lines has its
                    //partner on one side only.  A pair's lines further out can be nearly as strong as its own, so
                    //when the asymmetries are close, the other reading stays as the alternate.
                    if(pair.asymmetry() < single.asymmetry())
                    {
                        chosen = pair;
                        alternate = single;
                    }
                    else
                    {
                        alternate = pair;
                    }

                    ambiguous = Math.abs(pair.asymmetry() - single.asymmetry()) < AMBIGUOUS_DB;
                }
                else if(pair.significance() > single.significance())
                {
                    chosen = pair;
                }
            }

            lines[p] = line(power, chosen, chosen == pair, binHz);
            alternates[p] = ambiguous ? line(power, alternate, alternate == pair, binHz) : null;
        }

        return new Detection(lines, alternates, binHz);
    }

    private static Line line(int power, Candidate candidate, boolean pair, double binHz)
    {
        return new Line(power, candidate.position() * binHz, candidate.strength(), candidate.width(), pair,
            candidate.detected());
    }

    /**
     * Line candidate of a search
     * @param bin of the line, or a pair's center
     * @param position of the line in bins, interpolated
     * @param strength against the neighborhood (the weaker line of a pair)
     * @param significance strength over the threshold
     * @param asymmetry in dB: of a single line's sidebands at the symbol rate, or of a pair's lines
     * @param width of the line in bins either side of its center
     */
    private record Candidate(int bin, double position, double strength, double significance, double asymmetry,
                             int width)
    {
        boolean detected()
        {
            return significance >= 1.0;
        }

        /**
         * Indicates if this single line is one of the pair's lines
         */
        boolean memberOf(Candidate pair, int pairHalf)
        {
            int tolerance = LINE_WIDTH + Math.max(width, pair.width());
            return Math.abs(bin - (pair.bin() - pairHalf)) <= tolerance ||
                Math.abs(bin - (pair.bin() + pairHalf)) <= tolerance;
        }
    }

    /**
     * Searches a spectrum for the strongest single line, and pair of lines, of a width
     * @param spectrum averaged, indexed by FFT bin
     * @param width of the line in bins either side of its center: the power is summed across the width
     * @param range of bins either side of DC searched for the line or the pair's center
     * @param pairHalf the pair's lines are either side of the center, in bins, or 0 not to search pairs
     * @param excluded bin that has no line, or Integer.MIN_VALUE
     * @return single line and pair candidates; the pair is null when it isn't searched
     */
    private Candidate[] search(double[] spectrum, int width, int range, int pairHalf, int excluded)
    {
        //Sidebands at the symbol rate and the pair's lines are within twice the pair half of the center
        int extent = range + 2 * pairHalf + 2;
        Strengths strengths = new Strengths(spectrum, width, extent);
        strengths.exclude(excluded, LINE_WIDTH + width);
        int searched = 2 * range + 1;

        //Smoothed bins of a noise spectrum have more degrees of freedom: a Hann window's bins overlap by about a third
        int blocks = (int)Math.round(mBlocks * Math.max(1.0, (2 * width + 1) / 1.5));
        double singleThreshold = Math.max(MIN_STRENGTH, threshold(blocks, searched * WIDTHS.length, 1));
        double pairThreshold = Math.max(MIN_STRENGTH, threshold(blocks, searched * WIDTHS.length, 2));

        int best = 0;

        for(int bin = -range; bin <= range; bin++)
        {
            if(strengths.at(bin) > strengths.at(best))
            {
                best = bin;
            }
        }

        //Asymmetries from the peaks within the tolerance of the positions, which the rounding of the pair half to
        //whole bins puts a bin or two off
        int tolerance = LINE_WIDTH + width;
        double singleAsymmetry = pairHalf > 0 ? Math.abs(decibels(strengths.peakWithin(best - 2 * pairHalf,
            tolerance)) - decibels(strengths.peakWithin(best + 2 * pairHalf, tolerance))) : 0.0;
        Candidate single = new Candidate(best, position(spectrum, best, width), strengths.at(best),
            strengths.at(best) / singleThreshold, singleAsymmetry, width);

        if(pairHalf <= LINE_WIDTH + width)
        {
            return new Candidate[]{single, null};
        }

        int bestPair = 0;
        double bestPairStrength = -1.0;

        for(int bin = -range; bin <= range; bin++)
        {
            double strength = Math.min(strengths.peakNear(bin - pairHalf), strengths.peakNear(bin + pairHalf));

            if(strength > bestPairStrength)
            {
                bestPairStrength = strength;
                bestPair = bin;
            }
        }

        int lower = strengths.peakBinNear(bestPair - pairHalf);
        int upper = strengths.peakBinNear(bestPair + pairHalf);
        double center = (position(spectrum, lower, width) + position(spectrum, upper, width)) / 2.0;
        double pairAsymmetry = Math.abs(decibels(strengths.peakWithin(bestPair - pairHalf, tolerance)) -
            decibels(strengths.peakWithin(bestPair + pairHalf, tolerance)));
        Candidate pair = new Candidate(bestPair, center, bestPairStrength, bestPairStrength / pairThreshold,
            pairAsymmetry, width);
        return new Candidate[]{single, pair};
    }

    /**
     * Line strengths of a spectrum's bins from -extent to +extent around DC: the power summed across the line's width,
     * against the median of the same sums in the neighborhood beside it.
     */
    private class Strengths
    {
        private final double[] mStrengths;
        private final int mExtent;

        Strengths(double[] spectrum, int width, int extent)
        {
            mExtent = extent;

            //Sums of the line's width, with room for the neighborhoods
            int gap = width + LINE_WIDTH;
            int span = NEIGHBORHOOD + 3 * width;
            int stride = Math.max(1, width / 2);
            int margin = span + 1;
            double[] sums = new double[2 * (extent + margin) + 1];
            int sumOffset = extent + margin;

            for(int bin = -extent - margin; bin <= extent + margin; bin++)
            {
                double sum = 0.0;

                for(int x = bin - width; x <= bin + width; x++)
                {
                    sum += spectrum[index(x)];
                }

                sums[bin + sumOffset] = sum;
            }

            mStrengths = new double[2 * extent + 1];
            double[] neighborhood = new double[2 * (span / stride + 1)];

            for(int bin = -extent; bin <= extent; bin++)
            {
                int count = 0;

                for(int distance = gap + 1; distance <= span; distance += stride)
                {
                    neighborhood[count++] = sums[bin - distance + sumOffset];
                    neighborhood[count++] = sums[bin + distance + sumOffset];
                }

                Arrays.sort(neighborhood, 0, count);
                double median = neighborhood[count / 2];
                mStrengths[bin + extent] = median > 0 ? sums[bin + sumOffset] / median : 0.0;
            }
        }

        double at(int bin)
        {
            return Math.abs(bin) <= mExtent ? mStrengths[bin + mExtent] : 0.0;
        }

        /**
         * Clears the strengths within the half width of the bin
         */
        void exclude(int bin, int halfWidth)
        {
            if(bin == Integer.MIN_VALUE)
            {
                return;
            }

            for(int x = bin - halfWidth; x <= bin + halfWidth; x++)
            {
                if(Math.abs(x) <= mExtent)
                {
                    mStrengths[x + mExtent] = 0.0;
                }
            }
        }

        /**
         * Strongest strength within a bin of the bin
         */
        double peakNear(int bin)
        {
            return Math.max(at(bin), Math.max(at(bin - 1), at(bin + 1)));
        }

        /**
         * Strongest strength within the tolerance of the bin
         */
        double peakWithin(int bin, int tolerance)
        {
            double peak = 0.0;

            for(int x = bin - tolerance; x <= bin + tolerance; x++)
            {
                peak = Math.max(peak, at(x));
            }

            return peak;
        }

        /**
         * Bin of the strongest strength within a bin of the bin
         */
        int peakBinNear(int bin)
        {
            int best = bin;

            for(int x = bin - 1; x <= bin + 1; x++)
            {
                if(at(x) > at(best))
                {
                    best = x;
                }
            }

            return best;
        }
    }

    private static double decibels(double ratio)
    {
        return 10.0 * Math.log10(Math.max(ratio, 1E-6));
    }

    /**
     * Array index of a signed bin
     */
    private int index(int bin)
    {
        return ((bin % mSize) + mSize) % mSize;
    }

    /**
     * Position in bins of a line at the signed bin: interpolated from the neighboring bins for a narrow line, or the
     * power centroid across a wide line's width
     */
    private double position(double[] spectrum, int bin, int width)
    {
        if(width == 0)
        {
            double alpha = spectrum[index(bin - 1)];
            double beta = spectrum[index(bin)];
            double gamma = spectrum[index(bin + 1)];
            double denominator = alpha - 2.0 * beta + gamma;
            double offset = denominator != 0 ? 0.5 * (alpha - gamma) / denominator : 0.0;
            return bin + Math.max(-0.5, Math.min(0.5, offset));
        }

        //Centroid of the power above the lowest bin at the edges of the width
        double floor = Math.min(spectrum[index(bin - width - 1)], spectrum[index(bin + width + 1)]);
        double weighted = 0.0;
        double total = 0.0;

        for(int x = bin - width; x <= bin + width; x++)
        {
            double excess = Math.max(0.0, spectrum[index(x)] - floor);
            weighted += excess * x;
            total += excess;
        }

        return total > 0 ? weighted / total : bin;
    }

    /**
     * Line strength threshold, against the neighborhood median, for the expected number of false lines in a search.
     *
     * An average of K noise power bins is Gamma(K) distributed, so the chance that a bin exceeds t times its mean is
     * the Poisson sum exp(-Kt) * sum (Kt)^j / j! for j below K.  The neighborhood median of the bins estimates their
     * mean times the Gamma median, about 1 - 1 / (3K) of the mean.
     *
     * @param blocks averaged, K
     * @param searched bins in the search
     * @param lines that must all exceed the threshold: 1 for a single line, 2 for a pair, whose lines are each the
     * strongest of three bins
     */
    public double threshold(int blocks, int searched, int lines)
    {
        //Each line of a pair is the strongest of three bins
        double target = Math.pow(Math.min(1.0, mExpectedFalseLines / searched), 1.0 / lines) / (lines > 1 ? 3.0 : 1.0);
        double low = 1.0;
        double high = 1000.0;

        for(int iteration = 0; iteration < 60; iteration++)
        {
            double middle = Math.sqrt(low * high);

            if(gammaTail(blocks, middle) > target)
            {
                low = middle;
            }
            else
            {
                high = middle;
            }
        }

        double median = Math.max(0.3, 1.0 - 1.0 / (3.0 * blocks));
        return high / median;
    }

    /**
     * Chance that the average of K unit mean exponential variables exceeds t
     */
    static double gammaTail(int k, double t)
    {
        double x = k * t;
        double logTerm = -x;
        double sum = Math.exp(logTerm);

        for(int j = 1; j < k; j++)
        {
            logTerm += Math.log(x) - Math.log(j);
            sum += Math.exp(logTerm);
        }

        return Math.min(1.0, sum);
    }

    /**
     * A line, or the strongest candidate for one
     * @param power that the signal was raised to
     * @param hertz position of the line (a pair's center) in the power's spectrum: power times the carrier offset
     * @param strength against the neighborhood median (the weaker of a pair)
     * @param width of the line in bins either side of its center
     * @param pair when it's a pair of lines half the symbol rate either side of the position
     * @param detected when the strength exceeds the threshold
     */
    public record Line(int power, double hertz, double strength, int width, boolean pair, boolean detected)
    {
        /**
         * Carrier offset in Hertz that the line indicates
         */
        public double carrierOffset()
        {
            return hertz / power;
        }

        /**
         * Strength in dB
         */
        public double strengthDb()
        {
            return strength > 0 ? 10.0 * Math.log10(strength) : 0.0;
        }
    }

    /**
     * Pattern of power lines, from the lowest power that has a line
     */
    public enum Pattern
    {
        CARRIER("Carrier", 0),
        FSK_TONES("FSK tones", 0),
        BPSK("BPSK", 2),
        MSK("MSK", 0),
        QPSK("QPSK", 4),
        PI4_QPSK("\u03C0/4 QPSK", 4),
        PSK8("8PSK", 8),
        NONE("No power lines", 0);

        private final String mLabel;
        private final int mPskOrder;

        Pattern(String label, int pskOrder)
        {
            mLabel = label;
            mPskOrder = pskOrder;
        }

        /**
         * Display label
         */
        public String getLabel()
        {
            return mLabel;
        }

        /**
         * PSK order of the pattern, or 0 when it isn't a phase shift keyed constellation
         */
        public int getPskOrder()
        {
            return mPskOrder;
        }
    }

    /**
     * Classification of the power lines
     * @param pattern of the lines
     * @param line that decided the pattern, or null for NONE
     * @param confirmed when the next power up also has a line where the pattern puts it: twice the position
     * @param ambiguous when the lines read as a single line or a pair equally well, e.g. QPSK or pi/4 QPSK
     */
    public record Classification(Pattern pattern, Line line, boolean confirmed, boolean ambiguous)
    {
        public static final Classification NONE = new Classification(Pattern.NONE, null, false, false);

        /**
         * Carrier offset in Hertz, or NaN for NONE
         */
        public double carrierOffset()
        {
            return line != null ? line.carrierOffset() : Double.NaN;
        }
    }

    /**
     * Detection result: the line, or the strongest candidate for one, of each power, indexed like POWERS
     * @param lines of the powers, null entries before any blocks
     * @param alternates other readings of the lines, when a detected single line is also one of a detected pair's
     * lines and the spectrum doesn't tell which it is, or null entries
     * @param binHz resolution of the spectra
     */
    public record Detection(Line[] lines, Line[] alternates, double binHz)
    {
        /**
         * Classifies the lines, without a prior carrier offset
         */
        public Classification classify()
        {
            return classify(Double.NaN);
        }

        /**
         * Classifies the lines.  A single line is a carrier at the first power, or the M-th power line of M-PSK; a
         * pair half the symbol rate either side of the center is FSK tones at the first power, MSK at the second and
         * pi/4 QPSK at the fourth.  The lowest power whose line the next power confirms decides, or else the lowest
         * power with a line: the levels of an FSK signal can make a line in a low power that the next doesn't confirm.
         * A carrier always needs the confirmation.
         *
         * A single line and a pair are both readings of the same comb of lines, half the symbol rate apart, so the
         * spectrum doesn't always tell them apart.  Then the reading whose carrier offset is nearest the prior offset
         * decides, and the classification is ambiguous.
         *
         * @param prior carrier offset in Hertz from another measurement, or NaN
         */
        public Classification classify(double prior)
        {
            Line[] chosen = lines.clone();
            boolean[] ambiguous = new boolean[POWERS.length];

            for(int p = 0; p < POWERS.length; p++)
            {
                Line alternate = alternates[p];

                if(alternate != null)
                {
                    ambiguous[p] = true;

                    if(!Double.isNaN(prior) && Math.abs(alternate.carrierOffset() - prior) <
                        Math.abs(chosen[p].carrierOffset() - prior))
                    {
                        chosen[p] = alternate;
                    }
                }
            }

            Classification first = null;

            for(int p = 0; p < POWERS.length; p++)
            {
                Line line = chosen[p];

                if(line == null || !line.detected())
                {
                    continue;
                }

                Pattern pattern = switch(POWERS[p])
                {
                    case 1 -> line.pair() ? Pattern.FSK_TONES : Pattern.CARRIER;
                    case 2 -> line.pair() ? Pattern.MSK : Pattern.BPSK;
                    case 4 -> line.pair() ? Pattern.PI4_QPSK : Pattern.QPSK;
                    default -> line.pair() ? null : Pattern.PSK8;
                };

                if(pattern == null)
                {
                    continue;
                }

                Classification classification = new Classification(pattern, line, confirmed(chosen, p, line),
                    ambiguous[p]);

                //A carrier has a line at twice its position in the 2nd power.  Without it, the line is a tone, e.g.
                //an FSK level held through a run of symbols.
                if(pattern == Pattern.CARRIER && !classification.confirmed())
                {
                    continue;
                }

                if(classification.confirmed())
                {
                    return classification;
                }

                if(first == null)
                {
                    first = classification;
                }
            }

            return first != null ? first : Classification.NONE;
        }

        /**
         * Indicates if the next power up has a single line at twice the line's position, within the error of the
         * two positions: a wide line's position is less certain, and doubling it doubles its error
         */
        private boolean confirmed(Line[] chosen, int index, Line line)
        {
            if(index + 1 >= POWERS.length || chosen[index + 1] == null)
            {
                return false;
            }

            Line next = chosen[index + 1];
            double tolerance = (2.5 + 2.0 * line.width() + next.width()) * binHz;
            return next.detected() && !next.pair() && Math.abs(next.hertz() - 2.0 * line.hertz()) <= tolerance;
        }

        /**
         * Line of the power, or null
         */
        public Line line(int power)
        {
            for(int p = 0; p < POWERS.length; p++)
            {
                if(POWERS[p] == power)
                {
                    return lines[p];
                }
            }

            return null;
        }

        /**
         * Compact description of each power's line, for diagnostics
         */
        @Override
        public String toString()
        {
            StringBuilder sb = new StringBuilder();

            for(Line line: lines)
            {
                if(line != null)
                {
                    sb.append(String.format("x%d %s %5.1f dB @%8.1f%s | ", line.power(), line.pair() ? "pair  " :
                        "single", line.strengthDb(), line.hertz(), line.detected() ? "*" : " "));
                }
            }

            return sb.toString();
        }
    }
}
