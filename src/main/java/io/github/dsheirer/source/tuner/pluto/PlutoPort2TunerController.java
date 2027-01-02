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

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Port 2 (RX2) of a PlutoSDR that uses both receive ports.  The device belongs to the port 1
 * {@link PlutoTunerController}: this controller receives the RX2 samples from its stream, and shares its frequency,
 * frequency correction, sample rate and lock (one lock, so that the ports can't deadlock each other).
 *
 * Moving the frequency, or changing the frequency correction, of either port moves both, since the receivers share
 * one local oscillator.  A port can only move the frequency while the other port has no channels.  The sample rate is
 * set on port 1.
 */
public class PlutoPort2TunerController extends TunerController
{
    private static final Logger mLog = LoggerFactory.getLogger(PlutoPort2TunerController.class);
    private final PlutoTunerController mPort1;
    private boolean mSyncing;
    //Indicates if port 2's tuner is reserved, such as by a survey
    private volatile BooleanSupplier mReservation = () -> false;

    /**
     * Constructs an instance
     * @param port1 controller that owns the device
     * @param tunerErrorListener for errors
     */
    public PlutoPort2TunerController(PlutoTunerController port1, ITunerErrorListener tunerErrorListener)
    {
        super(tunerErrorListener);
        mPort1 = port1;
        setMiddleUnusableHalfBandwidth(0);
        setUsableBandwidthPercentage(port1.getUsableBandwidthPercent());
    }

    /**
     * Sets the check for a reservation of port 2's tuner.
     */
    void setReservation(BooleanSupplier reservation)
    {
        mReservation = reservation;
    }

    /**
     * Indicates if port 2 has channels, its tuner is reserved or the gain optimizer is measuring it.
     */
    boolean isPortInUse()
    {
        return isLockedSampleRate() || isFrequencyHeld() || mReservation.getAsBoolean();
    }

    /**
     * Port 1 controller, which owns the device
     */
    public PlutoTunerController getPort1()
    {
        return mPort1;
    }

    /**
     * The lock of port 1: both ports share one lock.
     *
     * Note: the TunerController constructor calls this before mPort1 is assigned, so it uses this controller's own
     * lock until then.
     */
    @Override
    public ReentrantLock getLock()
    {
        PlutoTunerController port1 = mPort1;
        return port1 != null ? port1.getLock() : super.getLock();
    }

    @Override
    public void start() throws SourceException
    {
        mPort1.attachPort2(this);
    }

    @Override
    public void stop()
    {
        mPort1.detachPort2(this);
        mNativeBufferBroadcaster.clear();
    }

    @Override
    public TunerType getTunerType()
    {
        return TunerType.PLUTOSDR_RX2;
    }

    @Override
    public int getBufferSampleCount()
    {
        return mPort1.getBufferSampleCount();
    }

    @Override
    public double getCurrentSampleRate()
    {
        return mPort1.getCurrentSampleRate();
    }

    /**
     * Applies the port 2 settings.  The frequency, frequency correction and sample rate are port 1's, so only the
     * frequency limits are taken from the configuration.  Auto-PPM stays off on port 2: both ports share one
     * correction, and decoders on both ports correcting it would fight each other, so it runs on port 1 only.
     */
    @Override
    public void apply(TunerConfiguration config) throws SourceException
    {
        getLock().lock();

        try
        {
            if(config.getMinimumFrequency() > 0)
            {
                setMinimumFrequency(Math.max(config.getMinimumFrequency(), mPort1.getMinimumTunableFrequency()));
            }

            if(config.getMaximumFrequency() > 0)
            {
                setMaximumFrequency(Math.min(config.getMaximumFrequency(), mPort1.getMaximumTunableFrequency()));
            }

            getTunerFrequencyErrorManager().setEnabled(false);
            config.setAutoPPMCorrectionEnabled(false);
            config.setFrequency(mPort1.getFrequency());
            config.setFrequencyCorrection(mPort1.getFrequencyCorrection());
            sync(mPort1.getFrequency(), mPort1.getFrequencyCorrection(), mPort1.getCurrentSampleRate());
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public long getTunedFrequency() throws SourceException
    {
        return mFrequencyController.getTunedFrequency();
    }

    /**
     * Port 1 tunes the shared local oscillator, so this doesn't touch the device.
     */
    @Override
    public void setTunedFrequency(long frequency) throws SourceException
    {
        //No-op
    }

    /**
     * Moves the shared frequency of both ports, when port 1 has no channels and isn't reserved.
     */
    @Override
    public void setFrequency(long frequency) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mSyncing)
            {
                super.setFrequency(frequency);
                return;
            }

            mPort1.setFrequencyForPort2(frequency);
            sync(mPort1.getFrequency(), mPort1.getFrequencyCorrection(), mPort1.getCurrentSampleRate());
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Sets the frequency correction of both ports: the receivers share one crystal, so a correction measured on either
     * port applies to both.
     */
    @Override
    public void setFrequencyCorrection(double correction) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mSyncing)
            {
                super.setFrequencyCorrection(correction);
            }
            else
            {
                //Port 1 syncs this port
                mPort1.setFrequencyCorrection(correction);
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Takes port 1's frequency, frequency correction and sample rate.  Called by port 1 with the shared lock held.
     */
    void sync(long frequency, double correction, double sampleRate)
    {
        mSyncing = true;

        try
        {
            if(sampleRate > 0)
            {
                mFrequencyController.setSampleRate((int)sampleRate);
            }

            if(correction != getFrequencyCorrection())
            {
                super.setFrequencyCorrection(correction);
            }

            if(frequency > 0 && frequency != getFrequency())
            {
                //Port 2's own frequency limits can't keep it from following port 1
                long minimum = getMinimumFrequency();
                long maximum = getMaximumFrequency();
                setFrequencyExtents(Math.min(minimum, frequency), Math.max(maximum, frequency));
                super.setFrequency(frequency);
                setFrequencyExtents(minimum, maximum);
            }
        }
        catch(SourceException e)
        {
            mLog.error("PlutoSDR port 2 couldn't follow port 1 to [" + frequency + "] Hz", e);
        }
        finally
        {
            mSyncing = false;
        }
    }

    /**
     * Delivers a buffer of RX2 samples from port 1's stream thread.
     */
    void dispatch(INativeBuffer buffer)
    {
        broadcast(buffer);
    }

    @Override
    public void addBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            super.addBufferListener(listener);
            mPort1.updateStreaming();
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public void removeBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            super.removeBufferListener(listener);
            mPort1.updateStreaming();
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Gain ladder of receiver 2 for the gain optimizer, or null when manual gain isn't available.
     */
    @Override
    public GainLadder getGainLadder()
    {
        return mPort1.getGainLadder(1);
    }

    /**
     * Gain control mode of receiver 2.
     */
    public PlutoGainMode getGainMode()
    {
        return mPort1.getGainMode(1);
    }

    public void setGainMode(PlutoGainMode mode) throws SourceException
    {
        mPort1.setGainMode(1, mode);
    }

    /**
     * Manual gain of receiver 2.
     */
    public int getGain()
    {
        return mPort1.getGain(1);
    }

    public void setGain(int gain) throws SourceException
    {
        mPort1.setGain(1, gain);
    }
}
