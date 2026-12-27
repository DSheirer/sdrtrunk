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
 * Course and speed data extension: CSE/SPD.  A value that isn't known is sent as spaces or periods.
 */
public class CourseSpeed extends DataExtension
{
    private static final IntField COURSE = IntField.length24(0);
    private static final IntField SEPARATOR = IntField.length8(24);
    private static final IntField SPEED = IntField.length24(32);
    private static final int UNKNOWN_SPACES = 0x202020;
    private static final int UNKNOWN_PERIODS = 0x2E2E2E;

    /**
     * Constructs an instance
     */
    public CourseSpeed(InformationField information, int start)
    {
        super(information, start);
    }

    private boolean isKnown(IntField field)
    {
        return getInformation().getDecimal(field, getStart()) != InformationField.INVALID;
    }

    private boolean isUnknown(IntField field)
    {
        int value = getInformation().getInt(field, getStart());
        return value == UNKNOWN_SPACES || value == UNKNOWN_PERIODS;
    }

    @Override
    public boolean isValid()
    {
        return getInformation().getInt(SEPARATOR, getStart()) == '/' && (isKnown(COURSE) || isUnknown(COURSE)) &&
            (isKnown(SPEED) || isUnknown(SPEED)) && getCourse() <= 360;
    }

    /**
     * Course in degrees, or 0 when it's not known
     */
    public int getCourse()
    {
        return isKnown(COURSE) ? getInformation().getDecimal(COURSE, getStart()) : 0;
    }

    /**
     * Speed in knots, or 0 when it's not known
     */
    public int getSpeed()
    {
        return isKnown(SPEED) ? getInformation().getDecimal(SPEED, getStart()) : 0;
    }

    @Override
    public String toString()
    {
        return "HDG:" + (isKnown(COURSE) ? getCourse() : "?") + " SPD:" + (isKnown(SPEED) ? getSpeed() : "?") + " KTS";
    }
}
