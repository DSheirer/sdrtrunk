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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Direction finding bearing, number, range and quality that follows the course and speed: /BRG/NRQ
 */
public class BearingReport
{
    /**
     * Length in octets
     */
    public static final int LENGTH = 8;
    private static final String[] BEAMWIDTHS = {"USELESS", "<240 DEG", "<120 DEG", "<64 DEG", "<32 DEG", "<16 DEG",
        "<8 DEG", "<4 DEG", "<2 DEG", "<1 DEG"};
    private static final IntField SEPARATOR_1 = IntField.length8(0);
    private static final IntField BEARING = IntField.length24(8);
    private static final IntField SEPARATOR_2 = IntField.length8(32);
    private static final IntField NUMBER = IntField.length8(40);
    private static final IntField RANGE = IntField.length8(48);
    private static final IntField QUALITY = IntField.length8(56);

    private final InformationField mInformation;
    private final int mStart;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the first separator
     */
    public BearingReport(InformationField information, int start)
    {
        mInformation = information;
        mStart = start;
    }

    private int get(IntField field)
    {
        return mInformation.getDecimal(field, mStart);
    }

    /**
     * Indicates if the content is a bearing report
     */
    public boolean isValid()
    {
        return mInformation.getInt(SEPARATOR_1, mStart) == '/' && mInformation.getInt(SEPARATOR_2, mStart) == '/' &&
            get(BEARING) >= 0 && get(BEARING) <= 360 && get(NUMBER) >= 0 && get(RANGE) >= 0 && get(QUALITY) >= 0;
    }

    /**
     * Bearing to the signal in degrees
     */
    public int getBearing()
    {
        return get(BEARING);
    }

    /**
     * Number of hits relative to the period: 0 is meaningless, 8 is 100 percent and 9 is a manual report.
     */
    public int getNumber()
    {
        return get(NUMBER);
    }

    /**
     * Range in miles
     */
    public int getRange()
    {
        return 1 << get(RANGE);
    }

    /**
     * Bearing accuracy for a quality value, 0 - 9
     */
    public static String getAccuracy(int quality)
    {
        return BEAMWIDTHS[quality];
    }

    /**
     * Quality value, 0 - 9
     */
    public int getQuality()
    {
        return get(QUALITY);
    }

    @Override
    public String toString()
    {
        return "BEARING:" + getBearing() + (getNumber() > 0 ? " RANGE:" + getRange() + " MILES ACCURACY:" +
            getAccuracy(getQuality()) : " (NO SIGNAL)");
    }
}
