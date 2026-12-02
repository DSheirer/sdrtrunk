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

package io.github.dsheirer.settings.identifier.talkgroup;

import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.settings.identifier.IntegerFormat;

/**
 * Talkgroup and radio ID formatter for the Motorola Type II protocol.  Both are 16-bit values.
 */
public class MotorolaTypeIITalkgroupFormatter extends AbstractIntegerFormatter
{
    public static final int DECIMAL_WIDTH = 5;
    public static final int HEXADECIMAL_WIDTH = 4;

    /**
     * Formats the talkgroup identifier to the specified format and width.
     */
    public static String format(TalkgroupIdentifier identifier, IntegerFormat format, boolean fixedWidth)
    {
        return format(identifier.getValue(), format, fixedWidth);
    }

    /**
     * Formats the radio identifier to the specified format and width.
     */
    public static String format(RadioIdentifier identifier, IntegerFormat format, boolean fixedWidth)
    {
        return format(identifier.getValue(), format, fixedWidth);
    }

    private static String format(int value, IntegerFormat format, boolean fixedWidth)
    {
        switch(format)
        {
            case DECIMAL:
            case FORMATTED:
                return fixedWidth ? toDecimal(value, DECIMAL_WIDTH) : String.valueOf(value);
            case HEXADECIMAL:
                return fixedWidth ? toHex(value, HEXADECIMAL_WIDTH) : toHex(value);
            default:
                throw new IllegalArgumentException("Unrecognized integer format: " + format);
        }
    }

    @Override
    public String format(int value, IntegerFormat integerFormat)
    {
        return format(value, integerFormat, false);
    }
}
