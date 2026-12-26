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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * Information field of an APRS message.
 *
 * APRS content is mostly ASCII characters in fixed width fields, but the position of a field varies with the content
 * that precedes it.  Each part of a message (ie position, data extension or weather) defines its bit fields relative to
 * the part, and this class reads the fields at the octet where the part starts.  A field that extends beyond the end of
 * the information field, or doesn't contain the requested format, reads as INVALID.
 */
public class InformationField
{
    /**
     * Value for a field that isn't present or isn't valid
     */
    public static final int INVALID = Integer.MIN_VALUE;
    private static final IntField OCTET = IntField.length8(0);
    private static final int BASE_91_FIRST = '!';
    private static final int BASE_91_LAST = '{';

    private final BinaryMessage mMessage;
    private final int mOffset;
    private final int mLength;

    /**
     * Constructs an instance
     * @param message containing the information field
     * @param offset to the first bit of the information field
     * @param length of the information field in octets
     */
    public InformationField(BinaryMessage message, int offset, int length)
    {
        mMessage = message;
        mOffset = offset;

        //Some devices add a carriage return and/or line feed
        while(length > 0 && isLineEnding(message.getInt(OCTET, offset + (length - 1) * 8)))
        {
            length--;
        }

        mLength = length;
    }

    private static boolean isLineEnding(int octet)
    {
        return octet == '\r' || octet == '\n' || octet == 0;
    }

    /**
     * Length in octets
     */
    public int length()
    {
        return mLength;
    }

    /**
     * Indicates if the field is contained in the information field
     */
    public boolean contains(IntField field, int octet)
    {
        return octet >= 0 && octet * 8 + field.end() < mLength * 8;
    }

    /**
     * Reads a binary field
     * @param field relative to the octet
     * @param octet where the message part starts
     * @return value or INVALID
     */
    public int getInt(IntField field, int octet)
    {
        return contains(field, octet) ? mMessage.getInt(field, mOffset + octet * 8) : INVALID;
    }

    /**
     * Reads a fragmented binary field
     */
    public int getInt(FragmentedIntField field, int octet)
    {
        int last = field.indices()[field.indices().length - 1];
        return octet * 8 + last < mLength * 8 ? mMessage.getInt(field, mOffset + octet * 8) : INVALID;
    }

    /**
     * Reads a single bit flag
     * @param bit relative to the octet
     * @param octet where the message part starts
     */
    public boolean get(int bit, int octet)
    {
        return octet * 8 + bit < mLength * 8 && mMessage.get(mOffset + octet * 8 + bit);
    }

    /**
     * Reads the octet, or INVALID beyond the end.
     */
    public int getOctet(int octet)
    {
        return getInt(OCTET, octet);
    }

    /**
     * Indicates if the octet is the character
     */
    public boolean is(int octet, char character)
    {
        return getOctet(octet) == character;
    }

    /**
     * Indicates if the octet is a decimal digit
     */
    public boolean isDigit(int octet)
    {
        int value = getOctet(octet);
        return value >= '0' && value <= '9';
    }

    /**
     * Reads a field of ASCII characters as an unsigned integer
     * @param field with a whole number of octets, up to 4
     * @param octet where the message part starts
     * @param radix 10 or 16
     * @return value or INVALID if there's a character that isn't a digit
     */
    private int getNumber(IntField field, int octet, int radix)
    {
        if(!contains(field, octet))
        {
            return INVALID;
        }

        int value = 0;

        for(int bit = field.start(); bit < field.end(); bit += 8)
        {
            int digit = Character.digit(mMessage.getInt(OCTET, mOffset + octet * 8 + bit), radix);

            if(digit < 0)
            {
                return INVALID;
            }

            value = value * radix + digit;
        }

        return value;
    }

    /**
     * Reads a field of ASCII decimal digits
     */
    public int getDecimal(IntField field, int octet)
    {
        return getNumber(field, octet, 10);
    }

    /**
     * Reads a field of ASCII hexadecimal digits
     */
    public int getHexadecimal(IntField field, int octet)
    {
        return getNumber(field, octet, 16);
    }

    /**
     * Reads a field of ASCII decimal digits that can start with a minus sign
     */
    public int getSignedDecimal(IntField field, int octet)
    {
        if(contains(field, octet) && mMessage.getInt(OCTET, mOffset + octet * 8 + field.start()) == '-' &&
            field.width() > 8)
        {
            int value = getDecimal(IntField.range(field.start() + 8, field.end()), octet);
            return value == INVALID ? INVALID : -value;
        }

        return getDecimal(field, octet);
    }

    /**
     * Reads a base 91 field
     * @param field of up to 4 octets
     */
    public int getBase91(IntField field, int octet)
    {
        if(!contains(field, octet))
        {
            return INVALID;
        }

        int value = 0;

        for(int bit = field.start(); bit < field.end(); bit += 8)
        {
            int character = mMessage.getInt(OCTET, mOffset + octet * 8 + bit);

            if(character < BASE_91_FIRST || character > BASE_91_LAST)
            {
                return INVALID;
            }

            value = value * 91 + character - BASE_91_FIRST;
        }

        return value;
    }

    /**
     * Finds the character
     * @param character to find
     * @param start octet
     * @return octet or -1
     */
    public int indexOf(char character, int start)
    {
        for(int x = Math.max(0, start); x < mLength; x++)
        {
            if(is(x, character))
            {
                return x;
            }
        }

        return -1;
    }

    /**
     * Indicates if the information field contains the text at the octet.
     */
    public boolean startsWith(String text, int octet)
    {
        for(int x = 0; x < text.length(); x++)
        {
            if(!is(octet + x, text.charAt(x)))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Text from the start octet through the end of the information field
     */
    public String getText(int start)
    {
        return getText(start, mLength);
    }

    /**
     * Text from the start (inclusive) to the end (exclusive) octet, without surrounding whitespace.  APRS text is UTF-8,
     * with ISO-8859-1 for older devices.
     */
    public String getText(int start, int end)
    {
        start = Math.max(0, start);
        end = Math.min(end, mLength);

        if(start >= end)
        {
            return "";
        }

        byte[] octets = new byte[end - start];

        for(int x = 0; x < octets.length; x++)
        {
            int octet = getOctet(start + x);
            //Control characters can't be displayed
            octets[x] = (byte)(octet < ' ' || octet == 0x7F ? ' ' : octet);
        }

        try
        {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(octets)).toString().trim();
        }
        catch(CharacterCodingException e)
        {
            return new String(octets, StandardCharsets.ISO_8859_1).trim();
        }
    }
}
