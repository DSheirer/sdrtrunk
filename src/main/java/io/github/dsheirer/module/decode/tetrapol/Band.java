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
 * TETRAPOL air interface version (PAS 0001-2 4.1).  The two versions differ in the interleaving and differential
 * precoding of voice and data frames.  The VHF version is designed for radio frequencies below 150 MHz and the UHF
 * version for radio frequencies above 150 MHz.
 */
public enum Band
{
    VHF("VHF (below 150 MHz)"),
    UHF("UHF (above 150 MHz)");

    private final String mLabel;

    Band(String label)
    {
        mLabel = label;
    }

    /**
     * Air interface version that is normally used at the frequency.
     * @param frequency in Hertz
     * @return VHF below 150 MHz, otherwise UHF.
     */
    public static Band fromFrequency(long frequency)
    {
        return frequency > 0 && frequency < 150_000_000L ? VHF : UHF;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
