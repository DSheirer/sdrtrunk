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

package io.github.dsheirer.source.tuner.pluto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Measures the PlutoSDR sample stream: throughput, the delivered sample rate and the overflows that the Pluto reports
 * when the computer or USB link doesn't keep up.  Updated by the stream thread and read by the tuner editor.  Overflows
 * are also logged, at most once every 10 seconds, so that they're seen without the editor open.
 */
public class PlutoStreamMonitor
{
    private static final Logger mLog = LoggerFactory.getLogger(PlutoStreamMonitor.class);
    //USB 2.0 high speed sustains about 32 MBytes per second of bulk transfers
    public static final double USB2_BYTES_PER_SECOND = 32_000_000.0;
    private static final long WINDOW_NANOSECONDS = 1_000_000_000L;
    private static final long LOG_INTERVAL_MILLISECONDS = 10_000L;

    private final String mName;
    private boolean mStreaming;
    private int mReceivers;
    private double mExpectedSampleRate;
    private boolean mOverflowDetection;
    private long mWindowStart;
    private long mWindowBytes;
    private long mWindowSamples;
    private long mWindowOverflows;
    private double mBytesPerSecond;
    private double mSampleRate;
    private long mOverflowsLastSecond;
    private long mOverflows;
    private long mLastOverflow = -1;
    private long mTimeouts;
    private long mLastLog;
    private long mUnloggedOverflows;

    /**
     * Constructs an instance
     * @param name of the tuner, for the log
     */
    public PlutoStreamMonitor(String name)
    {
        mName = name;
    }

    /**
     * Resets the measurements for a stream that is starting.
     * @param receivers streamed
     * @param sampleRate set
     * @param overflowDetection true if the Pluto reports overflows
     */
    public synchronized void start(int receivers, double sampleRate, boolean overflowDetection)
    {
        mStreaming = true;
        mReceivers = receivers;
        mExpectedSampleRate = sampleRate;
        mOverflowDetection = overflowDetection;
        mWindowStart = System.nanoTime();
        mWindowBytes = 0;
        mWindowSamples = 0;
        mWindowOverflows = 0;
        mBytesPerSecond = 0;
        mSampleRate = 0;
        mOverflowsLastSecond = 0;
        mOverflows = 0;
        mLastOverflow = -1;
        mTimeouts = 0;
        mUnloggedOverflows = 0;
    }

    public synchronized void stop()
    {
        mStreaming = false;
    }

    /**
     * Updates the set sample rate, such as after a sample rate change while streaming.
     */
    public synchronized void setExpectedSampleRate(double sampleRate)
    {
        mExpectedSampleRate = sampleRate;
    }

    public synchronized void setOverflowDetection(boolean available)
    {
        mOverflowDetection = available;
    }

    /**
     * Records a buffer of samples.
     * @param bytes received
     * @param samples complex samples per receiver
     */
    public synchronized void buffer(long bytes, long samples)
    {
        mWindowBytes += bytes;
        mWindowSamples += samples;
        closeWindow(System.nanoTime());
    }

    /**
     * Records an overflow reported by the Pluto.
     */
    public synchronized void overflow()
    {
        mOverflows++;
        mWindowOverflows++;
        mUnloggedOverflows++;
        mLastOverflow = System.currentTimeMillis();

        if(mLastOverflow - mLastLog >= LOG_INTERVAL_MILLISECONDS)
        {
            mLog.warn(mName + " dropped samples: the Pluto's buffer overflowed " + mUnloggedOverflows + " time(s) " +
                    "- the computer or USB link isn't keeping up.  Total overflows: " + mOverflows + ".  Measured " +
                    String.format("%.1f of %.1f MB/s", mBytesPerSecond / 1e6, getExpectedBytesPerSecond() / 1e6));
            mLastLog = mLastOverflow;
            mUnloggedOverflows = 0;
        }
    }

    /**
     * Records a buffer refill that timed out.
     */
    public synchronized void timeout()
    {
        mTimeouts++;
    }

    private void closeWindow(long now)
    {
        long elapsed = now - mWindowStart;

        if(elapsed >= WINDOW_NANOSECONDS)
        {
            double seconds = elapsed / 1e9;
            mBytesPerSecond = mWindowBytes / seconds;
            mSampleRate = mWindowSamples / seconds;
            mOverflowsLastSecond = mWindowOverflows;
            mWindowBytes = 0;
            mWindowSamples = 0;
            mWindowOverflows = 0;
            mWindowStart = now;
        }
    }

    private double getExpectedBytesPerSecond()
    {
        return mExpectedSampleRate * mReceivers * 4;
    }

    /**
     * Current measurements.
     */
    public synchronized PlutoStreamStatistics getStatistics()
    {
        if(!mStreaming)
        {
            return PlutoStreamStatistics.IDLE;
        }

        //A stalled stream shows as zero after the window ends
        long now = System.nanoTime();
        double bytesPerSecond = mBytesPerSecond;
        double sampleRate = mSampleRate;

        if(now - mWindowStart > 2 * WINDOW_NANOSECONDS)
        {
            bytesPerSecond = 0;
            sampleRate = 0;
        }

        long sinceOverflow = mLastOverflow < 0 ? -1 : System.currentTimeMillis() - mLastOverflow;
        return new PlutoStreamStatistics(true, mReceivers, bytesPerSecond, getExpectedBytesPerSecond(), sampleRate,
                mExpectedSampleRate, bytesPerSecond / USB2_BYTES_PER_SECOND, mOverflows, mOverflowsLastSecond,
                sinceOverflow, mOverflowDetection, mTimeouts);
    }
}
