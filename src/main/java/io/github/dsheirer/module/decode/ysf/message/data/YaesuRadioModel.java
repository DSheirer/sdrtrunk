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

package io.github.dsheirer.module.decode.ysf.message.data;

/**
 * Yaesu radio model code carried in the GPS position data (octet 4).
 */
public enum YaesuRadioModel
{
    FT_1D(0x24, "FT-1D"),
    FTM_400D(0x25, "FTM-400D"),
    DR_1X(0x26, "DR-1X"),
    FT_991(0x27, "FT-991"),
    FT_2D(0x28, "FT-2D"),
    FTM_100D(0x29, "FTM-100D"),
    UNKNOWN(-1, "UNKNOWN");

    private final int mValue;
    private final String mLabel;

    YaesuRadioModel(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Lookup the radio model from the code value.
     */
    public static YaesuRadioModel fromValue(int value)
    {
        for(YaesuRadioModel model : values())
        {
            if(model.mValue == value)
            {
                return model;
            }
        }

        return UNKNOWN;
    }
}
