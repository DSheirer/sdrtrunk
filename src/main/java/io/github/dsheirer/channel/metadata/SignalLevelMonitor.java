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
package io.github.dsheirer.channel.metadata;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.settings.SettingsType;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.LongSupplier;

/**
 * Measures a channel's baseband power once a second, in dBFS, from the average power of the first sample buffer that
 * arrives after each interval.  Other buffers are not processed.  The measurement only runs while the enabled supplier
 * returns true.
 *
 * The level is measured on the channel's baseband output, after the channelizer, decimation and filter gain, so it's
 * a relative level that can differ between channelizer types and channel bandwidths for the same RF signal.
 */
public class SignalLevelMonitor extends Module implements IComplexSamplesListener
{
    private static final long INTERVAL_MS = 1000;

    private final BooleanSupplier mEnabled;
    private final DoubleConsumer mListener;
    private final Runnable mClearListener;
    private final LongSupplier mClock;
    private final Listener<ComplexSamples> mSamplesListener = this::process;
    private final AtomicBoolean mMeasuring = new AtomicBoolean();
    private final AtomicBoolean mRegistered = new AtomicBoolean();
    //Claimed by the sample thread for each measurement, and set to 0 from other threads to measure on the next buffer
    private final AtomicLong mNextMeasurement = new AtomicLong();
    private volatile boolean mStopped;

    /**
     * @param enabled supplier that is checked for each buffer, so the measurement can be turned on or off at any time
     * @param listener to receive each level in dBFS
     * @param clearListener to run when the level is no longer current: the measurement is turned off, or the channel
     * is reset or stopped
     */
    public SignalLevelMonitor(BooleanSupplier enabled, DoubleConsumer listener, Runnable clearListener)
    {
        this(enabled, listener, clearListener, System::currentTimeMillis);
    }

    /**
     * Constructs an instance with a clock in milliseconds, for testing.
     */
    SignalLevelMonitor(BooleanSupplier enabled, DoubleConsumer listener, Runnable clearListener, LongSupplier clock)
    {
        mEnabled = enabled;
        mListener = listener;
        mClearListener = clearListener;
        mClock = clock;
    }

    /**
     * Level in dBFS for the average power, or negative infinity for no power.
     */
    static double toDb(double averagePower)
    {
        return averagePower > 0 ? 10.0 * Math.log10(averagePower) : Double.NEGATIVE_INFINITY;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return mSamplesListener;
    }

    private void process(ComplexSamples samples)
    {
        if(mStopped)
        {
            return;
        }

        if(!mEnabled.getAsBoolean())
        {
            clearIfMeasuring();
            return;
        }

        long now = mClock.getAsLong();
        long next = mNextMeasurement.get();

        //A reset from another thread between the get and the set fails the set, and the next buffer is measured
        if(now < next || !mNextMeasurement.compareAndSet(next, now + INTERVAL_MS))
        {
            return;
        }

        float[] i = samples.i();
        float[] q = samples.q();

        if(i.length == 0)
        {
            mNextMeasurement.set(0);
            return;
        }

        double powerSum = 0;

        for(int x = 0; x < i.length; x++)
        {
            powerSum += i[x] * i[x] + q[x] * q[x];
        }

        mMeasuring.set(true);
        mListener.accept(toDb(powerSum / i.length));

        //The setting can be turned off, or the monitor stopped, while this buffer was measured, after they cleared the
        //level.  The level just sent is then cleared again so it doesn't stay on the channel.
        if(mStopped || !mEnabled.getAsBoolean())
        {
            mMeasuring.set(false);
            mClearListener.run();
        }
    }

    /**
     * Clears the level if one was sent since the last clear.  Reads before writing, since this runs for every buffer
     * while the measurement is off.
     */
    private void clearIfMeasuring()
    {
        if(mMeasuring.get() && mMeasuring.compareAndSet(true, false))
        {
            mNextMeasurement.set(0);
            mClearListener.run();
        }
    }

    /**
     * Clears the level as soon as the setting is turned off, since no buffers may arrive to notice the change.
     */
    @Subscribe
    public void settingsUpdated(SettingsType settingsType)
    {
        if(settingsType == SettingsType.TUNER && !mEnabled.getAsBoolean())
        {
            clearIfMeasuring();
        }
    }

    @Override
    public void reset()
    {
        clearIfMeasuring();
        mNextMeasurement.set(0);
    }

    @Override
    public void start()
    {
        mStopped = false;

        if(mRegistered.compareAndSet(false, true))
        {
            MyEventBus.getGlobalEventBus().register(this);
        }
    }

    @Override
    public void stop()
    {
        mStopped = true;

        //A chain can stop modules that it didn't start, and the event bus throws on unregistering an unknown listener
        if(mRegistered.compareAndSet(true, false))
        {
            MyEventBus.getGlobalEventBus().unregister(this);
        }

        clearIfMeasuring();
    }
}
