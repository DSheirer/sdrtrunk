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
 * Uncompressed position: DDMM.hhN/DDDMM.hhW$ with the symbol table identifier between the latitude and the longitude
 * and the symbol code at the end.  Position ambiguity replaces the least significant digits with spaces.
 */
public class UncompressedPosition extends Position
{
    private static final int LENGTH = 19;
    private static final IntField LATITUDE_DEGREES = IntField.length16(0);
    private static final IntField LATITUDE_MINUTES_TENS = IntField.length8(16);
    private static final IntField LATITUDE_MINUTES_UNITS = IntField.length8(24);
    private static final IntField LATITUDE_DECIMAL_POINT = IntField.length8(32);
    private static final IntField LATITUDE_MINUTES_TENTHS = IntField.length8(40);
    private static final IntField LATITUDE_MINUTES_HUNDREDTHS = IntField.length8(48);
    private static final IntField LATITUDE_HEMISPHERE = IntField.length8(56);
    private static final IntField SYMBOL_TABLE = IntField.length8(64);
    private static final IntField LONGITUDE_DEGREES = IntField.length24(72);
    private static final IntField LONGITUDE_MINUTES_TENS = IntField.length8(96);
    private static final IntField LONGITUDE_MINUTES_UNITS = IntField.length8(104);
    private static final IntField LONGITUDE_DECIMAL_POINT = IntField.length8(112);
    private static final IntField LONGITUDE_MINUTES_TENTHS = IntField.length8(120);
    private static final IntField LONGITUDE_MINUTES_HUNDREDTHS = IntField.length8(128);
    private static final IntField LONGITUDE_HEMISPHERE = IntField.length8(136);
    private static final IntField SYMBOL_CODE = IntField.length8(144);
    //Digits that ambiguity can omit, most significant digit first
    private static final IntField[] LATITUDE_DIGITS = {LATITUDE_MINUTES_TENS, LATITUDE_MINUTES_UNITS,
        LATITUDE_MINUTES_TENTHS, LATITUDE_MINUTES_HUNDREDTHS};
    private static final IntField[] LONGITUDE_DIGITS = {LONGITUDE_MINUTES_TENS, LONGITUDE_MINUTES_UNITS,
        LONGITUDE_MINUTES_TENTHS, LONGITUDE_MINUTES_HUNDREDTHS};

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the position
     */
    public UncompressedPosition(InformationField information, int start)
    {
        super(information, start);
    }

    @Override
    public int getLength()
    {
        return LENGTH;
    }

    private int getCharacter(IntField field)
    {
        return getInformation().getInt(field, getStart());
    }

    /**
     * Digit value, where a digit that is omitted by ambiguity is zero
     */
    private int getDigit(IntField field, int minimumAmbiguity)
    {
        return getAmbiguity() >= minimumAmbiguity ? 0 : getInformation().getDecimal(field, getStart());
    }

    @Override
    public int getAmbiguity()
    {
        int ambiguity = 0;

        while(ambiguity < LATITUDE_DIGITS.length &&
            getCharacter(LATITUDE_DIGITS[LATITUDE_DIGITS.length - 1 - ambiguity]) == ' ')
        {
            ambiguity++;
        }

        return ambiguity;
    }

    private double getLatitudeMinutes()
    {
        return toMinutes(getDigit(LATITUDE_MINUTES_TENS, 4), getDigit(LATITUDE_MINUTES_UNITS, 3),
            getDigit(LATITUDE_MINUTES_TENTHS, 2), getDigit(LATITUDE_MINUTES_HUNDREDTHS, 1), getAmbiguity());
    }

    private double getLongitudeMinutes()
    {
        return toMinutes(getDigit(LONGITUDE_MINUTES_TENS, 4), getDigit(LONGITUDE_MINUTES_UNITS, 3),
            getDigit(LONGITUDE_MINUTES_TENTHS, 2), getDigit(LONGITUDE_MINUTES_HUNDREDTHS, 1), getAmbiguity());
    }

    /**
     * Indicates if the field is one of the two hemisphere characters, without regard to case.
     */
    private boolean isHemisphere(IntField field, char positive, char negative)
    {
        int character = Character.toUpperCase(getCharacter(field));
        return character == positive || character == negative;
    }

    @Override
    public boolean isValid()
    {
        InformationField information = getInformation();

        if(!information.contains(SYMBOL_CODE, getStart()) || getCharacter(LATITUDE_DECIMAL_POINT) != '.' ||
            getCharacter(LONGITUDE_DECIMAL_POINT) != '.' || !isHemisphere(LATITUDE_HEMISPHERE, 'N', 'S') ||
            !isHemisphere(LONGITUDE_HEMISPHERE, 'E', 'W') || !getSymbol().isValid())
        {
            return false;
        }

        if(information.getDecimal(LATITUDE_DEGREES, getStart()) == InformationField.INVALID ||
            information.getDecimal(LONGITUDE_DEGREES, getStart()) == InformationField.INVALID)
        {
            return false;
        }

        int digitCount = LATITUDE_DIGITS.length - getAmbiguity();

        for(int x = 0; x < digitCount; x++)
        {
            if(information.getDecimal(LATITUDE_DIGITS[x], getStart()) == InformationField.INVALID ||
                information.getDecimal(LONGITUDE_DIGITS[x], getStart()) == InformationField.INVALID)
            {
                return false;
            }
        }

        double latitudeMinutes = getLatitudeMinutes();
        double longitudeMinutes = getLongitudeMinutes();
        return latitudeMinutes >= 0 && latitudeMinutes < 60 && longitudeMinutes >= 0 && longitudeMinutes < 60 &&
            Math.abs(getLatitude()) <= 90.0 && Math.abs(getLongitude()) <= 180.0;
    }

    @Override
    public double getLatitude()
    {
        return toDegrees(getInformation().getDecimal(LATITUDE_DEGREES, getStart()), getLatitudeMinutes(),
            Character.toUpperCase(getCharacter(LATITUDE_HEMISPHERE)) == 'N');
    }

    @Override
    public double getLongitude()
    {
        return toDegrees(getInformation().getDecimal(LONGITUDE_DEGREES, getStart()), getLongitudeMinutes(),
            Character.toUpperCase(getCharacter(LONGITUDE_HEMISPHERE)) == 'E');
    }

    @Override
    public APRSSymbol getSymbol()
    {
        return new APRSSymbol((char)getCharacter(SYMBOL_TABLE), (char)getCharacter(SYMBOL_CODE));
    }
}
