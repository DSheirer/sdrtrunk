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

import io.github.dsheirer.settings.source.ChannelizerType;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.TunerEvent;

/**
 * Tuner for a receive port of a PlutoSDR.  When both ports are in use, each has its own tuner, but they share one
 * frequency and sample rate.  A reservation of either tuner, such as by a survey that retunes it, therefore counts for
 * both: the tuner manager doesn't source channels from the other port, where they would hold the shared frequency.
 */
abstract class PlutoPortTuner extends Tuner
{
    private volatile PlutoPortTuner mOtherPort;

    PlutoPortTuner(TunerController controller, ITunerErrorListener tunerErrorListener, ChannelizerType channelizerType)
    {
        super(controller, tunerErrorListener, channelizerType);
    }

    /**
     * Sets the tuner of the other port, or null when this port is used alone.
     */
    void setOtherPort(PlutoPortTuner otherPort)
    {
        mOtherPort = otherPort;
    }

    /**
     * Indicates if this port's own tuner is reserved.
     */
    boolean isPortReserved()
    {
        return super.isReserved();
    }

    /**
     * Reserves this port's tuner, unless the other port is reserved or has channels, which hold the shared frequency.
     */
    @Override
    public boolean reserve(String holder)
    {
        //Both ports share this lock, so they can't both be reserved at the same time
        getTunerController().getLock().lock();

        try
        {
            PlutoPortTuner other = mOtherPort;

            if(other != null && (other.isPortReserved() || other.getTunerController().isLockedSampleRate()))
            {
                return false;
            }

            return super.reserve(holder);
        }
        finally
        {
            getTunerController().getLock().unlock();
        }
    }

    @Override
    public void release(String holder)
    {
        //The same lock order as reserve()
        getTunerController().getLock().lock();

        try
        {
            super.release(holder);
        }
        finally
        {
            getTunerController().getLock().unlock();
        }
    }

    /**
     * Indicates if either port is reserved.
     */
    @Override
    public boolean isReserved()
    {
        PlutoPortTuner other = mOtherPort;
        return super.isReserved() || (other != null && other.isPortReserved());
    }

    /**
     * Holder of this port's reservation, or a description of what holds the other port, or null.
     */
    @Override
    public String getReservation()
    {
        String reservation = super.getReservation();
        PlutoPortTuner other = mOtherPort;

        if(reservation != null || other == null)
        {
            return reservation;
        }

        String otherReservation = other.getPortReservation();

        if(otherReservation != null)
        {
            return otherReservation + " on the other port";
        }

        return other.getTunerController().isLockedSampleRate() ? "channels on the other port" : null;
    }

    private String getPortReservation()
    {
        return super.getReservation();
    }

    /**
     * Broadcasts the event, and tells the other port's listeners, such as its editor, when this port's lock or
     * reservation changed, since that decides whether they can change the shared settings.
     */
    @Override
    protected void broadcast(TunerEvent tunerEvent)
    {
        super.broadcast(tunerEvent);
        PlutoPortTuner other = mOtherPort;

        if(other != null && (tunerEvent.getEvent() == TunerEvent.Event.UPDATE_LOCK_STATE ||
                tunerEvent.getEvent() == TunerEvent.Event.UPDATE_RESERVATION))
        {
            other.otherPortChanged(tunerEvent.getEvent());
        }
    }

    /**
     * Tells this port's listeners that the other port's lock or reservation changed.
     */
    void otherPortChanged(TunerEvent.Event event)
    {
        super.broadcast(new TunerEvent(this, event));
    }
}
