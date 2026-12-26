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
 * Area object descriptor data extension, Tyy/Cxx: the shape and color of an area, with its size as offsets from the
 * object position.
 */
public class AreaDescriptor extends DataExtension
{
    private static final String[] SHAPES = {"OPEN CIRCLE", "LINE RIGHT", "OPEN ELLIPSE", "OPEN TRIANGLE", "OPEN BOX",
        "FILLED CIRCLE", "LINE LEFT", "FILLED ELLIPSE", "FILLED TRIANGLE", "FILLED BOX"};
    private static final String[] COLORS = {"BLACK", "BLUE", "GREEN", "CYAN", "RED", "VIOLET", "YELLOW", "GRAY"};
    private static final IntField TYPE = IntField.length8(0);
    private static final IntField LATITUDE_OFFSET = IntField.length16(8);
    //The separator and the color: /0 to /7 for high intensity, /8 and /9 or 10 to 15 for low intensity colors.
    private static final IntField COLOR_SEPARATOR = IntField.length8(24);
    private static final IntField COLOR = IntField.length8(32);
    private static final IntField LONGITUDE_OFFSET = IntField.length16(40);
    /* The transmitted value is the square root of the offset in units of 1/1500 degree */
    private static final double OFFSET_SCALE = 1500.0;

    /**
     * Constructs an instance
     */
    public AreaDescriptor(InformationField information, int start)
    {
        super(information, start);
    }

    private int get(IntField field)
    {
        return getInformation().getDecimal(field, getStart());
    }

    private int getColorValue()
    {
        int tens = getInformation().getInt(COLOR_SEPARATOR, getStart()) == '1' ? 10 : 0;
        return tens + get(COLOR);
    }

    @Override
    public boolean isValid()
    {
        int separator = getInformation().getInt(COLOR_SEPARATOR, getStart());
        return get(TYPE) >= 0 && get(LATITUDE_OFFSET) >= 0 && (separator == '/' || separator == '1') &&
            get(COLOR) >= 0 && getColorValue() <= 15 && get(LONGITUDE_OFFSET) >= 0;
    }

    /**
     * Description of the shape
     */
    public String getShape()
    {
        return SHAPES[get(TYPE)];
    }

    /**
     * Description of the color
     */
    public String getColor()
    {
        int color = getColorValue();
        return (color >= COLORS.length ? "DIM " : "") + COLORS[color % COLORS.length];
    }

    /**
     * Latitude size in degrees
     */
    public double getLatitudeOffset()
    {
        int value = get(LATITUDE_OFFSET);
        return value * value / OFFSET_SCALE;
    }

    /**
     * Longitude size in degrees
     */
    public double getLongitudeOffset()
    {
        int value = get(LONGITUDE_OFFSET);
        return value * value / OFFSET_SCALE;
    }

    @Override
    public String toString()
    {
        return String.format("AREA:%s %s SIZE:%.4f x %.4f DEG", getColor(), getShape(), getLatitudeOffset(),
            getLongitudeOffset());
    }
}
