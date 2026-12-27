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

package io.github.dsheirer.module.decode.moto.type;

/**
 * Strength of the background noise reduction for analog voice on a Motorola Type II traffic channel: the most that
 * the background is turned down.
 */
public enum NoiseReduction
{
    OFF("Off", 0.0),
    GENTLE("Gentle", 9.0),
    STRONG("Strong", 18.0);

    private final String mLabel;
    private final double mLimit;

    NoiseReduction(String label, double limit)
    {
        mLabel = label;
        mLimit = limit;
    }

    /**
     * @return the most that the background is turned down, in dB
     */
    public double getLimit()
    {
        return mLimit;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
