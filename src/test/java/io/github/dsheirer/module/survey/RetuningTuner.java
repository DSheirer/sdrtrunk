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
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.LoggingTunerErrorListener;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.manager.PolyphaseChannelSourceManager;

/**
 * Tuner that delivers the samples of a band in real time, for tests of surveys that retune
 */
class RetuningTuner extends Tuner
{
    /**
     * Samples of the band
     */
    interface Band
    {
        /**
         * Fills the buffer
         * @param center frequency tuned
         * @param position of the first sample since the tuner started
         * @param samples interleaved I and Q to fill
         */
        void read(long center, long position, float[] samples);
    }

    RetuningTuner(int sampleRate, long frequency, Band band) throws SourceException
    {
        super(new Controller(sampleRate, frequency, band), new LoggingTunerErrorListener());
        setChannelSourceManager(new PolyphaseChannelSourceManager(getTunerController()));
    }

    @Override
    public String getPreferredName()
    {
        return "Retuning Test Tuner";
    }

    @Override
    public String getUniqueID()
    {
        return getPreferredName();
    }

    @Override
    public TunerClass getTunerClass()
    {
        return TunerClass.TEST_TUNER;
    }

    @Override
    public TunerType getTunerType()
    {
        return TunerType.TEST;
    }

    @Override
    public double getSampleSize()
    {
        return 16.0;
    }

    @Override
    public int getMaximumUSBBitsPerSecond()
    {
        return 0;
    }

    private static class Controller extends TunerController
    {
        private static final int BUFFERS_PER_SECOND = 20;
        private final int mRate;
        private final Band mBand;
        private volatile long mCenter;
        private volatile boolean mRunning;

        private Controller(int sampleRate, long frequency, Band band) throws SourceException
        {
            super(new LoggingTunerErrorListener());
            mRate = sampleRate;
            mBand = band;
            mCenter = frequency;
            setMinimumFrequency(1_000_000);
            setMaximumFrequency(2_000_000_000);
            setMiddleUnusableHalfBandwidth(0);
            setUsableBandwidthPercentage(0.9);
            mFrequencyController.setFrequency(frequency);
            mFrequencyController.setSampleRate(sampleRate);
        }

        @Override
        public void start()
        {
            mRunning = true;
            Thread thread = new Thread(this::run, "retuning test tuner");
            thread.setDaemon(true);
            thread.start();
        }

        private void run()
        {
            int count = mRate / BUFFERS_PER_SECOND;
            long start = System.currentTimeMillis();

            for(long buffer = 0; mRunning; buffer++)
            {
                float[] samples = new float[2 * count];
                mBand.read(mCenter, buffer * count, samples);
                long time = start + buffer * 1000 / BUFFERS_PER_SECOND;
                long wait = time + 1000 / BUFFERS_PER_SECOND - System.currentTimeMillis();

                if(wait > 0)
                {
                    try
                    {
                        Thread.sleep(wait);
                    }
                    catch(InterruptedException e)
                    {
                        return;
                    }
                }

                broadcast(new FloatNativeBuffer(samples, time, mRate / 1000.0f));
            }
        }

        @Override
        public void stop()
        {
            mRunning = false;
        }

        @Override
        protected boolean isSampleDropMonitorSupported()
        {
            return false;
        }

        @Override
        public TunerType getTunerType()
        {
            return TunerType.TEST;
        }

        @Override
        public int getBufferSampleCount()
        {
            return mRate / BUFFERS_PER_SECOND;
        }

        @Override
        public long getTunedFrequency()
        {
            return mCenter;
        }

        @Override
        public void setTunedFrequency(long frequency)
        {
            mCenter = frequency;
        }

        @Override
        public double getCurrentSampleRate()
        {
            return mRate;
        }
    }
}
