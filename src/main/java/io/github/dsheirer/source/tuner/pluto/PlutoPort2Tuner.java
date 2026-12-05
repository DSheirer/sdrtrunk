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
import io.github.dsheirer.source.tuner.TunerClass;

/**
 * Port 2 (RX2) of a PlutoSDR that uses both receive ports.
 */
public class PlutoPort2Tuner extends Tuner
{
    private static final double SAMPLE_SIZE_12_BIT = 12.0;

    /**
     * Constructs an instance
     * @param controller for port 2
     * @param tunerErrorListener to listen for errors from this tuner
     * @param channelizerType for the channelizer
     */
    public PlutoPort2Tuner(PlutoPort2TunerController controller, ITunerErrorListener tunerErrorListener,
                           ChannelizerType channelizerType)
    {
        super(controller, tunerErrorListener, channelizerType);
    }

    public PlutoPort2TunerController getController()
    {
        return (PlutoPort2TunerController)getTunerController();
    }

    @Override
    public String getPreferredName()
    {
        return PlutoTuner.getPreferredName(getController().getPort1().getDeviceInfo(), true);
    }

    @Override
    public String getUniqueID()
    {
        PlutoDeviceInformation info = getController().getPort1().getDeviceInfo();
        return (info != null ? info.serial() : "PlutoSDR") + "-RX2";
    }

    @Override
    public TunerClass getTunerClass()
    {
        return TunerClass.PLUTOSDR;
    }

    @Override
    public double getSampleSize()
    {
        return SAMPLE_SIZE_12_BIT;
    }

    @Override
    public int getMaximumUSBBitsPerSecond()
    {
        //Port 1 carries both receivers on the USB link
        return 0;
    }
}
