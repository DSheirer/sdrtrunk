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

/**
 * Receive ports used by a PlutoSDR.  The AD9361/AD9363 has two receivers that share one local oscillator and one
 * sample clock, so both ports always cover the same frequency range at the same sample rate.  With both ports in use,
 * each port is a separate tuner, and each has its own gain.
 */
public enum PlutoPortMode
{
    RX1("Port 1 (RX1)", true, false),
    RX2("Port 2 (RX2)", false, true),
    BOTH("Both ports (two tuners)", true, true);

    public static final PlutoPortMode DEFAULT = RX1;
    private final String mLabel;
    private final boolean mUsesRx1;
    private final boolean mUsesRx2;

    PlutoPortMode(String label, boolean usesRx1, boolean usesRx2)
    {
        mLabel = label;
        mUsesRx1 = usesRx1;
        mUsesRx2 = usesRx2;
    }

    /**
     * Indicates if the mode uses receiver 1
     */
    public boolean usesRx1()
    {
        return mUsesRx1;
    }

    /**
     * Indicates if the mode uses receiver 2, which needs a Pluto in two-receiver (2r2t) mode
     */
    public boolean usesRx2()
    {
        return mUsesRx2;
    }

    /**
     * Number of receivers streamed
     */
    public int getReceiverCount()
    {
        return (mUsesRx1 ? 1 : 0) + (mUsesRx2 ? 1 : 0);
    }

    /**
     * Receiver index (0 for RX1, 1 for RX2) of the PlutoSDR tuner itself.  With both ports in use, the PlutoSDR tuner
     * is port 1 and port 2 is a second tuner.
     */
    public int getPrimaryReceiver()
    {
        return mUsesRx1 ? 0 : 1;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
