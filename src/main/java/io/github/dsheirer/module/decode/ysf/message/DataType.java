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

package io.github.dsheirer.module.decode.ysf.message;

/**
 * FICH data type (DT): the communication mode of the frame.
 */
public enum DataType
{
    VD_MODE_1("V/D MODE 1", "VD1"),
    DATA_FULL_RATE("DATA FULL RATE", "DATA-FR"),
    VD_MODE_2("V/D MODE 2", "DN"),
    VOICE_FULL_RATE("VOICE FULL RATE", "VW");

    private final String mLabel;
    private final String mShortLabel;

    DataType(String label, String shortLabel)
    {
        mLabel = label;
        mShortLabel = shortLabel;
    }

    /**
     * Short label as used by Yaesu radios (DN = V/D mode type 2, VW = voice full rate).
     */
    public String getShortLabel()
    {
        return mShortLabel;
    }

    /**
     * Indicates if the data type carries voice.
     */
    public boolean hasVoice()
    {
        return this != DATA_FULL_RATE;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Lookup the data type from the 2-bit field value.
     */
    public static DataType fromValue(int value)
    {
        return values()[value & 0x3];
    }
}
