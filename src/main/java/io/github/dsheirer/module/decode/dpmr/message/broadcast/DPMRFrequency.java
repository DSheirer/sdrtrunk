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

package io.github.dsheirer.module.decode.dpmr.message.broadcast;

/**
 * Frequency coding for the BAND, SEP and FR/FT fields (clause 5.5.15): f = BAND start + (SEP x FR).
 */
public class DPMRFrequency
{
    private static final long[] BAND_START_MHZ = {0, 80, 160, 240, 320, 400, 480, 560, 640, 700, 750, 800, 850, 900};

    private DPMRFrequency()
    {
        //Static utility class
    }

    /**
     * Calculates the frequency.
     * @param band field value (0 - 13, 14 reserved and 15 custom)
     * @param separation true for 5.0 kHz or false for 3.125 kHz channel separation
     * @param channel number (FR or FT)
     * @return frequency in Hertz, or 0 for a reserved or custom band.
     */
    public static long getFrequency(int band, boolean separation, int channel)
    {
        if(band < 0 || band >= BAND_START_MHZ.length)
        {
            return 0;
        }

        return BAND_START_MHZ[band] * 1_000_000L + (long)channel * (separation ? 5000 : 3125);
    }
}
