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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Keeps the last moments of the tuner's samples while the survey dwells on a window, so that a capture has the start
 * of the transmission that triggered it, from before the survey detected the signal and started its channel.
 *
 * A capture opens a segment, which holds the kept buffers from the signal's onset and the buffers that follow, until
 * the capture's own channel has delivered its first samples.  The segment then extracts the signal's channel from its
 * buffers and joins it to the channel's samples.  Whichever channelizer made them, the channel's samples come from the
 * same tuner samples, so the two match where they overlap: the overlap gives the exact delay, phase and gain between
 * them, and the join has no gap, repeat or phase jump.
 *
 * One instance is for one window: its samples are at one center frequency and sample rate.  The buffers are kept as the
 * tuner delivered them and aren't copied.
 */
final class SurveyPreTrigger
{
    /**
     * Samples kept: covers detecting a signal (two 100 ms periods), the half second between the survey's looks, starting
     * the capture's channel, and a margin before the onset
     */
    static final long KEEP_MILLIS = 1500;
    /**
     * Longest time that a segment goes on after it's opened, for a channel that is slow to start
     */
    private static final long SEGMENT_LIMIT_MILLIS = 1500;
    /**
     * Most memory for the kept samples, when a high sample rate needs more: less time is kept
     */
    private static final long MAXIMUM_BYTES = Math.min(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8);
    /**
     * Channel samples that a join needs, and the part of them that is matched: not the first, while the channel's
     * filters fill, nor the last, which the extracted samples might not reach
     */
    static final int JOIN_MILLIS = 70;
    private static final int MATCH_START_MILLIS = 20;
    private static final int MATCH_MILLIS = 40;
    /**
     * Farthest that the match is searched from where the samples' timestamps put it
     */
    private static final int SEARCH_MILLIS = 150;
    /**
     * Least share of the overlap's power that matches for the join to be right
     */
    private static final double MINIMUM_MATCH = 0.5;
    /**
     * The joined samples are a multiple of this, as the channelizers' buffers are: the decoders' decimation filters
     * don't take other lengths, and the length of the capture decides the length of the last buffer read from it
     */
    static final int LENGTH_MULTIPLE = 1024;

    private final double mSampleRate;
    private final long mCenter;
    private final long mMaximumSamples;
    private final Deque<INativeBuffer> mBuffers = new ArrayDeque<>();
    private final List<Segment> mSegments = new ArrayList<>();
    private long mKept;
    private long mPosition;

    /**
     * Constructs an instance
     * @param sampleRate of the tuner in Hertz
     * @param center frequency of the tuner in Hertz
     */
    SurveyPreTrigger(double sampleRate, long center)
    {
        mSampleRate = sampleRate;
        mCenter = center;
        mMaximumSamples = Math.round(sampleRate * KEEP_MILLIS / 1000.0);
    }

    /**
     * Keeps the buffer.  Tuner thread.
     */
    synchronized void receive(INativeBuffer buffer)
    {
        int count = buffer.sampleCount();
        long maximum = Math.min(mMaximumSamples, MAXIMUM_BYTES / (buffer instanceof FloatNativeBuffer ? 8 : 4));
        mBuffers.addLast(buffer);
        mKept += count;
        mPosition += count;

        while(mBuffers.size() > 1 && mKept - mBuffers.peekFirst().sampleCount() >= maximum)
        {
            mKept -= mBuffers.removeFirst().sampleCount();
        }

        mSegments.removeIf(segment -> !segment.add(buffer, count));
    }

    /**
     * Number of samples received so far: the position of the next sample
     */
    synchronized long getPosition()
    {
        return mPosition;
    }

    /**
     * Opens a segment that starts at the onset of a signal
     * @param onset position of the signal's first sample
     * @param marginMillis kept from before the onset, as much of it as there is
     * @return segment, or null when the onset isn't kept (any more)
     */
    synchronized Segment open(long onset, long marginMillis)
    {
        long start = mPosition - mKept;

        if(onset < start || onset >= mPosition)
        {
            return null;
        }

        long position = Math.max(start, onset - Math.round(mSampleRate * marginMillis / 1000.0));

        Segment segment = new Segment(Math.round(mSampleRate * SEGMENT_LIMIT_MILLIS / 1000.0));

        for(INativeBuffer buffer: mBuffers)
        {
            int count = buffer.sampleCount();

            if(start + count > position)
            {
                if(segment.mBuffers.isEmpty())
                {
                    segment.mSkip = (int)(position - start);
                }

                segment.mBuffers.add(buffer);
            }

            start += count;
        }

        mSegments.add(segment);
        return segment;
    }

    private synchronized List<INativeBuffer> close(Segment segment)
    {
        mSegments.remove(segment);
        List<INativeBuffer> buffers = new ArrayList<>(segment.mBuffers);
        segment.mBuffers.clear();
        return buffers;
    }

    /**
     * Tuner samples from a signal's onset until its capture's channel delivers samples
     */
    final class Segment
    {
        private final List<INativeBuffer> mBuffers = new ArrayList<>();
        private int mSkip;
        private long mRemaining;

        private Segment(long limit)
        {
            mRemaining = limit;
        }

        private boolean add(INativeBuffer buffer, int count)
        {
            mBuffers.add(buffer);
            mRemaining -= count;
            return mRemaining > 0;
        }

        /**
         * Closes the segment without using it
         */
        void discard()
        {
            close(this);
        }

        /**
         * Closes the segment, extracts the signal's channel from it, and joins it to the channel's first samples
         * @param frequency of the channel in Hertz
         * @param first samples of the channel, at least JOIN_MILLIS
         * @param sampleRate of the channel in Hertz
         * @return the extracted samples followed by the channel's samples, or the channel's samples when they start
         * early enough, or null when they can't be joined
         */
        ComplexSamples join(long frequency, ComplexSamples first, double sampleRate)
        {
            List<INativeBuffer> buffers = close(this);
            int decimation = (int)Math.round(mSampleRate / sampleRate);

            if(buffers.isEmpty() || decimation < 1 ||
               Math.abs(mSampleRate / sampleRate - decimation) > decimation * 1E-6)
            {
                return null;
            }

            long start = buffers.getFirst().getTimestamp() + Math.round(mSkip * 1000.0 / mSampleRate);

            //The channelizer was behind the tuner, and the channel has the start already
            if(first.timestamp() <= start + MATCH_START_MILLIS)
            {
                return first;
            }

            //A recording of one channel is passed through as it is, centered on its own frequency
            double offset = decimation > 1 ? (frequency - mCenter) / mSampleRate : 0;
            Extractor extractor = new Extractor(offset, decimation);
            long position = -mSkip;
            double expected = 0;

            for(INativeBuffer buffer: buffers)
            {
                if(buffer.getTimestamp() <= first.timestamp())
                {
                    expected = (position + (first.timestamp() - buffer.getTimestamp()) * mSampleRate / 1000.0) /
                        decimation;
                }

                int skip = position < 0 ? (int)-position : 0;
                Iterator<ComplexSamples> iterator = buffer.iterator();

                while(iterator.hasNext())
                {
                    ComplexSamples samples = iterator.next();
                    int from = Math.min(skip, samples.i().length);
                    skip -= from;
                    extractor.receive(samples.i(), samples.q(), from);
                }

                position += buffer.sampleCount();
            }

            return SurveyPreTrigger.join(extractor.getI(), extractor.getQ(), first, sampleRate, expected);
        }
    }

    /**
     * Joins the extracted samples to the channel's samples where they match
     * @param i of the extracted samples
     * @param q of the extracted samples
     * @param first samples of the channel
     * @param sampleRate of the channel
     * @param expected index in the extracted samples of the channel's first sample, by their timestamps
     * @return joined samples, or null when they don't match
     */
    static ComplexSamples join(float[] i, float[] q, ComplexSamples first, double sampleRate, double expected)
    {
        int matchStart = (int)(sampleRate * MATCH_START_MILLIS / 1000.0);
        int matchLength = (int)(sampleRate * MATCH_MILLIS / 1000.0);
        float[] firstI = first.i();
        float[] firstQ = first.q();

        if(firstI.length < matchStart + matchLength || i.length < matchLength)
        {
            return null;
        }

        int reach = (int)(sampleRate * SEARCH_MILLIS / 1000.0);
        int last = i.length - matchLength;
        int from = (int)Math.max(0, Math.min(last, expected + matchStart - reach));
        int to = (int)Math.max(0, Math.min(last, expected + matchStart + reach));
        double firstPower = 0;
        double power = 0;

        for(int x = 0; x < matchLength; x++)
        {
            float a = firstI[matchStart + x];
            float b = firstQ[matchStart + x];
            firstPower += a * a + b * b;
            power += i[from + x] * i[from + x] + q[from + x] * q[from + x];
        }

        double best = 0;
        int bestIndex = -1;
        double gainI = 0;
        double gainQ = 0;

        for(int index = from; index <= to; index++)
        {
            float sumI = 0;
            float sumQ = 0;

            for(int x = 0; x < matchLength; x++)
            {
                float a = firstI[matchStart + x];
                float b = firstQ[matchStart + x];
                float c = i[index + x];
                float d = q[index + x];
                sumI += a * c + b * d;
                sumQ += b * c - a * d;
            }

            double match = power > 0 && firstPower > 0 ?
                ((double)sumI * sumI + (double)sumQ * sumQ) / (power * firstPower) : 0;

            if(match > best)
            {
                best = match;
                bestIndex = index;
                gainI = sumI / power;
                gainQ = sumQ / power;
            }

            if(index < to)
            {
                int next = index + matchLength;
                power += i[next] * i[next] + q[next] * q[next] - i[index] * i[index] - q[index] * q[index];
            }
        }

        if(best < MINIMUM_MATCH)
        {
            return null;
        }

        //The extracted samples up to the match, with the channel's gain and phase, and the channel's samples from there
        int length = bestIndex + firstI.length - matchStart;
        //Left out at the start, where the margin before the signal is
        int skip = length % LENGTH_MULTIPLE;

        if(skip > bestIndex)
        {
            return null;
        }

        length -= skip;
        int extracted = bestIndex - skip;
        float[] joinedI = new float[length];
        float[] joinedQ = new float[length];

        for(int x = 0; x < extracted; x++)
        {
            joinedI[x] = (float)(i[skip + x] * gainI - q[skip + x] * gainQ);
            joinedQ[x] = (float)(i[skip + x] * gainQ + q[skip + x] * gainI);
        }

        System.arraycopy(firstI, matchStart, joinedI, extracted, firstI.length - matchStart);
        System.arraycopy(firstQ, matchStart, joinedQ, extracted, firstI.length - matchStart);
        long timestamp = first.timestamp() - Math.round((extracted - matchStart) * 1000.0 / sampleRate);
        return new ComplexSamples(joinedI, joinedQ, timestamp);
    }

    /**
     * Mixes a channel to baseband and decimates it to the channel's sample rate, in two stages when the decimation has
     * a factor for the second
     */
    static final class Extractor
    {
        private static final int SECOND_STAGE = 4;
        private final double mOutputStep;
        private final Decimator mFirst;
        private final Decimator mSecond;
        private float[] mI = new float[16384];
        private float[] mQ = new float[16384];
        private int mCount;

        /**
         * Constructs an instance
         * @param offset of the channel from the center, as a share of the sample rate
         * @param decimation of the sample rate
         */
        Extractor(double offset, int decimation)
        {
            int second = 1;

            for(int factor = SECOND_STAGE; factor <= decimation / 2 && second == 1; factor++)
            {
                if(decimation % factor == 0)
                {
                    second = factor;
                }
            }

            int first = decimation / second;

            //Passes 0.4 of the output rate each side and stops at 0.6.  The first stage of two only has to stop what
            //would alias onto that.
            if(decimation == 1)
            {
                mFirst = new Decimator(new float[]{1}, 0, 1);
                mSecond = null;
            }
            else if(second == 1)
            {
                mFirst = new Decimator(lowPass(0.5 / decimation, 0.2 / decimation), offset, decimation);
                mSecond = null;
            }
            else
            {
                double pass = 0.6 / decimation;
                double stop = 1.0 / first - pass;
                mFirst = new Decimator(lowPass((pass + stop) / 2.0, stop - pass), offset, first);
                mSecond = new Decimator(lowPass(0.5 / second, 0.2 / second), 0, second);
            }

            mOutputStep = -2.0 * Math.PI * offset * first;
        }

        /**
         * Blackman windowed low pass filter with a gain of one
         * @param cutoff as a share of the sample rate
         * @param transition width as a share of the sample rate
         */
        private static float[] lowPass(double cutoff, double transition)
        {
            int length = (int)Math.ceil(5.5 / transition) | 1;
            double[] taps = new double[length];
            double sum = 0;

            for(int x = 0; x < length; x++)
            {
                double t = x - (length - 1) / 2.0;
                double window = 0.42 - 0.5 * Math.cos(2.0 * Math.PI * (x + 0.5) / length) +
                    0.08 * Math.cos(4.0 * Math.PI * (x + 0.5) / length);
                taps[x] = window * (t == 0 ? 2.0 * cutoff : Math.sin(2.0 * Math.PI * cutoff * t) / (Math.PI * t));
                sum += taps[x];
            }

            float[] scaled = new float[length];

            for(int x = 0; x < length; x++)
            {
                scaled[x] = (float)(taps[x] / sum);
            }

            return scaled;
        }

        void receive(float[] i, float[] q, int from)
        {
            int count = mFirst.process(i, q, from, i.length, mOutputStep);

            if(mSecond == null)
            {
                append(mFirst.mOutI, mFirst.mOutQ, count);
            }
            else
            {
                count = mSecond.process(mFirst.mOutI, mFirst.mOutQ, 0, count, 0);
                append(mSecond.mOutI, mSecond.mOutQ, count);
            }
        }

        private void append(float[] i, float[] q, int count)
        {
            if(mCount + count > mI.length)
            {
                int length = Math.max(mCount + count, mI.length * 2);
                mI = Arrays.copyOf(mI, length);
                mQ = Arrays.copyOf(mQ, length);
            }

            System.arraycopy(i, 0, mI, mCount, count);
            System.arraycopy(q, 0, mQ, mCount, count);
            mCount += count;
        }

        float[] getI()
        {
            return Arrays.copyOf(mI, mCount);
        }

        float[] getQ()
        {
            return Arrays.copyOf(mQ, mCount);
        }
    }

    /**
     * Decimating filter that passes the band around an offset, for a stream of samples
     */
    private static final class Decimator
    {
        private final float[] mTapsI;
        private final float[] mTapsQ;
        private final int mDecimation;
        private float[] mBufferI = new float[8192];
        private float[] mBufferQ = new float[8192];
        private int mFill;
        private int mStart;
        private long mOutputs;
        private float[] mOutI = new float[0];
        private float[] mOutQ = new float[0];

        private Decimator(float[] taps, double offset, int decimation)
        {
            mTapsI = new float[taps.length];
            mTapsQ = new float[taps.length];
            mDecimation = decimation;

            for(int x = 0; x < taps.length; x++)
            {
                double angle = -2.0 * Math.PI * offset * x;
                mTapsI[x] = (float)(taps[x] * Math.cos(angle));
                mTapsQ[x] = (float)(taps[x] * Math.sin(angle));
            }
        }

        /**
         * Filters the samples into the output arrays
         * @param step that the offset's phase turns between outputs, in radians
         * @return number of output samples
         */
        private int process(float[] i, float[] q, int from, int to, double step)
        {
            int length = to - from;
            //Samples before the next output's first aren't needed.  Between buffers it can be past the last.
            int drop = Math.min(mStart, mFill);

            if(drop > 0)
            {
                System.arraycopy(mBufferI, drop, mBufferI, 0, mFill - drop);
                System.arraycopy(mBufferQ, drop, mBufferQ, 0, mFill - drop);
                mFill -= drop;
                mStart -= drop;
            }

            if(mFill + length > mBufferI.length)
            {
                mBufferI = Arrays.copyOf(mBufferI, mFill + length);
                mBufferQ = Arrays.copyOf(mBufferQ, mFill + length);
            }

            System.arraycopy(i, from, mBufferI, mFill, length);
            System.arraycopy(q, from, mBufferQ, mFill, length);
            mFill += length;
            int outputs = Math.max(0, Math.floorDiv(mFill - mStart - mTapsI.length, mDecimation) + 1);

            if(mOutI.length < outputs)
            {
                mOutI = new float[outputs];
                mOutQ = new float[outputs];
            }

            for(int output = 0; output < outputs; output++)
            {
                float sumI = 0;
                float sumQ = 0;

                for(int x = 0; x < mTapsI.length; x++)
                {
                    float a = mBufferI[mStart + x];
                    float b = mBufferQ[mStart + x];
                    sumI += a * mTapsI[x] - b * mTapsQ[x];
                    sumQ += a * mTapsQ[x] + b * mTapsI[x];
                }

                if(step != 0)
                {
                    double angle = Math.IEEEremainder(step * mOutputs, 2.0 * Math.PI);
                    double cos = Math.cos(angle);
                    double sin = Math.sin(angle);
                    mOutI[output] = (float)(sumI * cos - sumQ * sin);
                    mOutQ[output] = (float)(sumI * sin + sumQ * cos);
                }
                else
                {
                    mOutI[output] = sumI;
                    mOutQ[output] = sumQ;
                }

                mOutputs++;
                mStart += mDecimation;
            }

            return outputs;
        }
    }
}
