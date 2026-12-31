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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.bits.LongField;

/**
 * Part of a message.  The fields are read from the binary message when they are accessed, and are relative to the first
 * bit of the part.
 */
public abstract class MessageFields
{
    private static final IntField CHARACTER = IntField.length8(0);
    private static final IntField RADIO_REGION = IntField.length16(0);
    private static final IntField RADIO_AGENCY = IntField.length16(16);
    private static final IntField RADIO_UNIT = IntField.length16(32);
    private final CorrectedBinaryMessage mMessage;
    private final int mOffset;

    /**
     * Constructs an instance
     * @param message that contains the part
     * @param offset to the first bit of the part
     */
    protected MessageFields(CorrectedBinaryMessage message, int offset)
    {
        mMessage = message;
        mOffset = offset;
    }

    /**
     * Complete message that contains this part
     */
    protected CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * First bit of this part in the message
     */
    protected int getOffset()
    {
        return mOffset;
    }

    /**
     * Number of octets from the start of this part to the end of the message
     */
    protected int getAvailableOctets()
    {
        return (mMessage.size() - mOffset) / 8;
    }

    protected int getInt(IntField field)
    {
        return mMessage.getInt(field, mOffset);
    }

    /**
     * Value of a field that repeats or that has a variable position
     * @param offset in bits from the field's position
     */
    protected int getInt(IntField field, int offset)
    {
        return mMessage.getInt(field, mOffset + offset);
    }

    protected int getInt(FragmentedIntField field)
    {
        return mMessage.getInt(field, mOffset);
    }

    protected int getInt(FragmentedIntField field, int offset)
    {
        return mMessage.getInt(field, mOffset + offset);
    }

    protected long getLong(LongField field)
    {
        return mMessage.getLong(field, mOffset);
    }

    protected long getLong(LongField field, int offset)
    {
        return mMessage.getLong(field, mOffset + offset);
    }

    /**
     * Hexadecimal value of octets
     * @param start bit
     * @param octets to include
     */
    protected String getHex(int start, int octets)
    {
        return mMessage.getHex(mOffset + start, mOffset + start + 8 * octets - 1);
    }

    /**
     * Radio identifier of six octets
     * @param start bit
     */
    protected TalkgroupSetBroadcast.Radio getRadio(int start)
    {
        return new TalkgroupSetBroadcast.Radio(getInt(RADIO_REGION, start), getInt(RADIO_AGENCY, start),
            getInt(RADIO_UNIT, start));
    }

    /**
     * Text that ends at the first zero octet or at the end of its field
     * @param start bit
     * @param octets in the field
     * @return text, or an empty string if it has a character that isn't printable
     */
    protected String getText(int start, int octets)
    {
        return getText(mMessage, mOffset + start, octets);
    }

    /**
     * Text that follows an octet with its length
     * @param start bit of the length
     */
    protected String getCountedText(int start)
    {
        return getText(start + 8, getInt(CHARACTER, start));
    }

    /**
     * Indicates if the length of a text is valid and all of its characters are printable
     * @param start bit of the length
     * @param maximum length
     */
    protected boolean isCountedText(int start, int maximum)
    {
        int length = getInt(CHARACTER, start);
        return length <= maximum && getCountedText(start).length() == length;
    }

    /**
     * Text that ends at the first zero octet or at the end of its field
     * @param message with the text
     * @param start bit in the message
     * @param octets in the field
     * @return text, or an empty string if it has a character that isn't printable
     */
    static String getText(CorrectedBinaryMessage message, int start, int octets)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < octets; x++)
        {
            int character = message.getInt(CHARACTER, start + 8 * x);

            if(character == 0)
            {
                break;
            }

            if(character < 32 || character > 126)
            {
                return "";
            }

            sb.append((char)character);
        }

        return sb.toString();
    }
}
