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

package io.github.dsheirer.module.decode.edacs.type;

/**
 * Signal rate of an EDACS channel, with the channel filter and nominal deviation for the rate.
 */
public enum SignalRate
{
    /**
     * Wideband control channels, and ProVoice working channels.  98% of the signal power is within 6 kHz of the
     * carrier.
     */
    WIDEBAND("Wideband (9600 baud)", 9600.0, 6000, 8000, 2400.0),

    /**
     * Narrowband control channels.  ITU-R M.2014 lists the emission as 8K50F1E: 8.5 kHz wide, for a deviation of
     * 1850 Hz.  This has not been measured on a live signal.  The decoder measures the levels that it uses.
     */
    NARROWBAND("Narrowband (4800 baud)", 4800.0, 4250, 6250, 1850.0);

    private final String mLabel;
    private final double mSymbolRate;
    private final int mFilterPass;
    private final int mFilterStop;
    private final double mNominalDeviation;

    /**
     * Constructs an instance
     * @param label for display
     * @param symbolRate in baud
     * @param filterPass channel filter pass frequency in Hertz
     * @param filterStop channel filter stop frequency in Hertz
     * @param nominalDeviation in Hertz, for the initial symbol levels before any are measured
     */
    SignalRate(String label, double symbolRate, int filterPass, int filterStop, double nominalDeviation)
    {
        mLabel = label;
        mSymbolRate = symbolRate;
        mFilterPass = filterPass;
        mFilterStop = filterStop;
        mNominalDeviation = nominalDeviation;
    }

    public double getSymbolRate()
    {
        return mSymbolRate;
    }

    public int getFilterPass()
    {
        return mFilterPass;
    }

    public int getFilterStop()
    {
        return mFilterStop;
    }

    public double getNominalDeviation()
    {
        return mNominalDeviation;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
