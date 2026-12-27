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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Mic-E position.  The latitude is encoded in the six characters of the AX.25 destination address, that also carry a
 * three bit message code, the north/south and east/west flags and a longitude offset.  The longitude, speed and course
 * are in the information field.
 *
 * A destination character is 0-9 for a digit with the flag clear, P-Y for a digit with the flag set (standard message
 * code), or A-J for a digit with the flag set (custom message code).  K, L and Z are the ambiguous digit equivalents.
 */
public class MicEPosition extends Position
{
    private static final int LENGTH = 8;

    //Destination address, where the characters are 7 bits, each followed by an address extension bit
    private static final IntField LATITUDE_DEGREES_TENS = IntField.length7(0);
    private static final IntField LATITUDE_DEGREES_UNITS = IntField.length7(8);
    private static final IntField LATITUDE_MINUTES_TENS = IntField.length7(16);
    private static final IntField LATITUDE_MINUTES_UNITS = IntField.length7(24);
    private static final IntField LATITUDE_MINUTES_TENTHS = IntField.length7(32);
    private static final IntField LATITUDE_MINUTES_HUNDREDTHS = IntField.length7(40);
    private static final IntField[] LATITUDE_CHARACTERS = {LATITUDE_DEGREES_TENS, LATITUDE_DEGREES_UNITS,
        LATITUDE_MINUTES_TENS, LATITUDE_MINUTES_UNITS, LATITUDE_MINUTES_TENTHS, LATITUDE_MINUTES_HUNDREDTHS};
    //A letter has the most significant of the 7 bits set, and P - Z also has the 0x10 bit set.
    private static final FragmentedIntField MESSAGE_CODE = FragmentedIntField.of(0, 8, 16);
    private static final FragmentedIntField MESSAGE_CODE_STANDARD = FragmentedIntField.of(2, 10, 18);
    private static final int NORTH_FLAG = 24;
    private static final int LONGITUDE_OFFSET_FLAG = 32;
    private static final int WEST_FLAG = 40;
    private static final int STANDARD_BIT_OFFSET = 2;

    //Information field, following the data type identifier
    private static final IntField LONGITUDE_DEGREES = IntField.length8(0);
    private static final IntField LONGITUDE_MINUTES = IntField.length8(8);
    private static final IntField LONGITUDE_MINUTES_HUNDREDTHS = IntField.length8(16);
    private static final IntField SPEED = IntField.length8(24);
    private static final IntField SPEED_COURSE = IntField.length8(32);
    private static final IntField COURSE = IntField.length8(40);
    private static final IntField SYMBOL_CODE = IntField.length8(48);
    private static final IntField SYMBOL_TABLE = IntField.length8(56);
    private static final int VALUE_OFFSET = 28;

    private final BinaryMessage mMessage;

    /**
     * Constructs an instance
     * @param message with the destination address
     * @param information field
     * @param start octet of the position
     */
    public MicEPosition(BinaryMessage message, InformationField information, int start)
    {
        super(information, start);
        mMessage = message;
    }

    @Override
    public int getLength()
    {
        return LENGTH;
    }

    /**
     * Digit value of a destination character: 0 for an ambiguous digit, or -1 if the character isn't valid.
     */
    private int getDigit(IntField field)
    {
        int character = mMessage.getInt(field);

        if(character >= '0' && character <= '9')
        {
            return character - '0';
        }
        else if(character >= 'A' && character <= 'J')
        {
            return character - 'A';
        }
        else if(character >= 'P' && character <= 'Y')
        {
            return character - 'P';
        }

        return isAmbiguous(field) ? 0 : -1;
    }

    private boolean isAmbiguous(IntField field)
    {
        int character = mMessage.getInt(field);
        return character == 'K' || character == 'L' || character == 'Z';
    }

    /**
     * Indicates if the flag of a destination character is set: P - Z
     * @param index of the character's most significant bit
     */
    private boolean isFlagSet(int index)
    {
        return mMessage.get(index) && mMessage.get(index + STANDARD_BIT_OFFSET);
    }

    private int getValue(IntField field)
    {
        return getInformation().getInt(field, getStart()) - VALUE_OFFSET;
    }

    /**
     * Message code bits, where L is a cleared flag even though it's a letter
     */
    private int getMessageCodeBits()
    {
        int code = mMessage.getInt(MESSAGE_CODE);

        for(int x = 0; x < 3; x++)
        {
            if(mMessage.getInt(LATITUDE_CHARACTERS[x]) == 'L')
            {
                code &= ~(4 >> x);
            }
        }

        return code;
    }

    /**
     * Mic-E message (status) code
     */
    public MicEMessageCode getMessageCode()
    {
        int code = getMessageCodeBits();
        return MicEMessageCode.fromValue(code, mMessage.getInt(MESSAGE_CODE_STANDARD) & code);
    }

    @Override
    public int getAmbiguity()
    {
        int ambiguity = 0;

        while(ambiguity < 4 && isAmbiguous(LATITUDE_CHARACTERS[LATITUDE_CHARACTERS.length - 1 - ambiguity]))
        {
            ambiguity++;
        }

        return ambiguity;
    }

    @Override
    public boolean isValid()
    {
        if(!getInformation().contains(SYMBOL_TABLE, getStart()) || !getSymbol().isValid())
        {
            return false;
        }

        for(IntField field : LATITUDE_CHARACTERS)
        {
            if(getDigit(field) < 0)
            {
                return false;
            }
        }

        int degrees = getLongitudeDegrees();
        int minutes = getLongitudeMinutes();
        int hundredths = getValue(LONGITUDE_MINUTES_HUNDREDTHS);
        return degrees >= 0 && minutes >= 0 && minutes < 60 && hundredths >= 0 && hundredths < 100 &&
            getDigit(LATITUDE_MINUTES_TENS) < 6 && getLatitude() >= -90.0 && getLatitude() <= 90.0 &&
            getLongitude() >= -180.0 && getLongitude() <= 180.0 && getValue(SPEED) >= 0 &&
            getValue(SPEED_COURSE) >= 0 && getValue(COURSE) >= 0;
    }

    @Override
    public double getLatitude()
    {
        double minutes = toMinutes(getDigit(LATITUDE_MINUTES_TENS), getDigit(LATITUDE_MINUTES_UNITS),
            getDigit(LATITUDE_MINUTES_TENTHS), getDigit(LATITUDE_MINUTES_HUNDREDTHS), getAmbiguity());
        return toDegrees(getDigit(LATITUDE_DEGREES_TENS) * 10 + getDigit(LATITUDE_DEGREES_UNITS), minutes,
            isFlagSet(NORTH_FLAG));
    }

    private int getLongitudeDegrees()
    {
        int degrees = getValue(LONGITUDE_DEGREES) + (isFlagSet(LONGITUDE_OFFSET_FLAG) ? 100 : 0);

        if(degrees >= 180 && degrees <= 189)
        {
            degrees -= 80;
        }
        else if(degrees >= 190 && degrees <= 199)
        {
            degrees -= 190;
        }

        return degrees;
    }

    private int getLongitudeMinutes()
    {
        int minutes = getValue(LONGITUDE_MINUTES);
        return minutes >= 60 ? minutes - 60 : minutes;
    }

    @Override
    public double getLongitude()
    {
        int minutes = getLongitudeMinutes();
        int hundredths = getValue(LONGITUDE_MINUTES_HUNDREDTHS);
        return toDegrees(getLongitudeDegrees(), toMinutes(minutes / 10, minutes % 10, hundredths / 10, hundredths % 10,
            getAmbiguity()), !isFlagSet(WEST_FLAG));
    }

    /**
     * Speed in knots
     */
    public int getSpeed()
    {
        int speed = getValue(SPEED) * 10 + getValue(SPEED_COURSE) / 10;
        return speed >= 800 ? speed - 800 : speed;
    }

    /**
     * Course in degrees, or 0 when it's not known
     */
    public int getCourse()
    {
        int course = getValue(SPEED_COURSE) % 10 * 100 + getValue(COURSE);
        return course >= 400 ? course - 400 : course;
    }

    @Override
    public APRSSymbol getSymbol()
    {
        return new APRSSymbol((char)getInformation().getInt(SYMBOL_TABLE, getStart()),
            (char)getInformation().getInt(SYMBOL_CODE, getStart()));
    }
}
