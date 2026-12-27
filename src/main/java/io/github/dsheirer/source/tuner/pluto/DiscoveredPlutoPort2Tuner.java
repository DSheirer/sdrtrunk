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
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.source.tuner.manager.DiscoveredUSBTuner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Port 2 (RX2) tuner of a PlutoSDR that uses both receive ports.  The tuner manager adds it when the PlutoSDR starts
 * in {@link PlutoPortMode#BOTH} mode, and removes it when the PlutoSDR stops.
 */
public class DiscoveredPlutoPort2Tuner extends DiscoveredTuner
{
    private static final Logger mLog = LoggerFactory.getLogger(DiscoveredPlutoPort2Tuner.class);
    public static final String ID_SUFFIX = " RX2";
    private final DiscoveredUSBTuner mPort1;
    private final ChannelizerType mChannelizerType;

    /**
     * Constructs an instance
     * @param port1 discovered PlutoSDR
     * @param channelizerType for the channelizer
     */
    public DiscoveredPlutoPort2Tuner(DiscoveredUSBTuner port1, ChannelizerType channelizerType)
    {
        mPort1 = port1;
        mChannelizerType = channelizerType;
    }

    /**
     * ID of the port 2 tuner of a discovered PlutoSDR.
     */
    public static String getId(DiscoveredTuner port1)
    {
        return port1.getId() + ID_SUFFIX;
    }

    /**
     * Discovered PlutoSDR (port 1), which owns the device and holds receiver 2's gain settings.
     */
    public DiscoveredUSBTuner getPort1()
    {
        return mPort1;
    }

    /**
     * Saves a new center frequency to port 1's configuration as well: port 1 sets the shared frequency at startup.
     */
    @Override
    public void setConfiguredFrequency(long frequency)
    {
        super.setConfiguredFrequency(frequency);
        mPort1.setConfiguredFrequency(frequency);
    }

    @Override
    public TunerClass getTunerClass()
    {
        return TunerClass.PLUTOSDR;
    }

    @Override
    public String getId()
    {
        return getId(mPort1);
    }

    @Override
    public void start()
    {
        if(isAvailable() && !hasTuner())
        {
            if(!(mPort1.getTuner() instanceof PlutoTuner plutoTuner))
            {
                setErrorMessage("PlutoSDR port 1 isn't running");
                return;
            }

            try
            {
                mTuner = new PlutoPort2Tuner(plutoTuner, new PlutoPort2TunerController(plutoTuner.getController(),
                        this), this, mChannelizerType);
                mTuner.start();
            }
            catch(SourceException se)
            {
                //Set error message to flag this tuner with error status and invoke stop()
                setErrorMessage(se.getMessage());
                mLog.error("Unable to start PlutoSDR port 2 - error: " + getErrorMessage());
            }
            catch(RuntimeException re)
            {
                mLog.error("Unable to start PlutoSDR port 2", re);
                setErrorMessage("Port 2 failed to start - " + re);
            }
        }
    }

    @Override
    public String toString()
    {
        return "PlutoSDR Port 2 - " + getId();
    }
}
