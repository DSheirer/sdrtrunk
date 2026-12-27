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

package io.github.dsheirer.module.decode.tetrapol;

/**
 * TETRAPOL signal polarity (PAS 0001-2 7.3).  Base station to mobile (downlink, including the control channel) and
 * mobile to mobile (direct mode) transmissions are spectrally inverted, and mobile to base station (uplink)
 * transmissions are not.  The polarity is a property of the link direction, so normally it is configured rather than
 * detected: a signal with the opposite polarity is a spectral image (for example from tuner overload), and accepting
 * both polarities doubles the sync lookalikes that a repeating frame can produce.  Automatic detection selects the
 * polarity from the sign of the sync correlation, for signals of unknown origin.
 */
public enum Polarity
{
    DOWNLINK("Downlink / Direct Mode (spectrally inverted)", false),
    UPLINK("Uplink (not inverted)", true),
    AUTOMATIC("Auto-Detect", false);

    private final String mLabel;
    private final boolean mInvertedSymbols;

    Polarity(String label, boolean invertedSymbols)
    {
        mLabel = label;
        mInvertedSymbols = invertedSymbols;
    }

    /**
     * Indicates if the FM discriminator symbols are inverted relative to the decoder's convention, where a positive
     * symbol is a 1.  The downlink spectral inversion maps M(k) = 1 to a positive symbol (sigma(k) = -(1 - 2M(k))), so
     * the downlink symbols are not inverted and the uplink symbols are.  Not applicable to automatic detection.
     */
    public boolean isInvertedSymbols()
    {
        return mInvertedSymbols;
    }

    /**
     * Indicates if the polarity is detected automatically from the sync correlation.
     */
    public boolean isAutomatic()
    {
        return this == AUTOMATIC;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
