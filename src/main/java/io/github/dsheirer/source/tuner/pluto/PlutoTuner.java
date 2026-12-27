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
import io.github.dsheirer.source.tuner.TunerClass;

/**
 * Analog Devices ADALM-PLUTO (PlutoSDR) tuner
 */
public class PlutoTuner extends PlutoPortTuner
{
    //The USB link carries 16-bit I and Q samples
    private static final int LINK_BITS_PER_SAMPLE = 32;
    private static final double SAMPLE_SIZE_12_BIT = 12.0;

    /**
     * Constructs an instance
     * @param controller for the PlutoSDR
     * @param tunerErrorListener to listen for errors from this tuner
     * @param channelizerType for the channelizer
     */
    public PlutoTuner(PlutoTunerController controller, ITunerErrorListener tunerErrorListener,
                      ChannelizerType channelizerType)
    {
        super(controller, tunerErrorListener, channelizerType);
        controller.setReservation(this::isPortReserved);
    }

    /**
     * PlutoSDR tuner controller
     */
    public PlutoTunerController getController()
    {
        return (PlutoTunerController)getTunerController();
    }

    @Override
    public String getPreferredName()
    {
        PlutoTunerController controller = getController();
        return getPreferredName(controller.getDeviceInfo(), controller.getPortMode() == PlutoPortMode.RX2);
    }

    /**
     * Name of a PlutoSDR tuner: "PlutoSDR serial" for port 1 and "PlutoSDR serial RX2" for port 2, so that a channel's
     * preferred tuner keeps meaning the same port in every port mode.
     */
    static String getPreferredName(PlutoDeviceInformation info, boolean port2)
    {
        return "PlutoSDR " + (info != null ? info.serial() : "") + (port2 ? " RX2" : "");
    }

    @Override
    public String getUniqueID()
    {
        PlutoDeviceInformation info = getController().getDeviceInfo();
        return info != null ? info.serial() : "PlutoSDR";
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
        //Both receivers at the highest rate
        return PlutoSampleRate.RATE_10_0.getRate() * LINK_BITS_PER_SAMPLE * 2;
    }
}
