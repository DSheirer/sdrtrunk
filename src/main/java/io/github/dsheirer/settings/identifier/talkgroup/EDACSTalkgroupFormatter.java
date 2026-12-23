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
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.settings.identifier.IntegerFormat;

/**
 * Talkgroup and radio ID formatter for EDACS.  The widths are for Extended Addressing: 16-bit talkgroups and 20-bit radio
 * IDs.  The formatted value of a Standard or Networked talkgroup is its agency-fleet-subfleet (AFS).  A value without its
 * identifier, as in an alias, does not say which addressing it is for, so its formatted value is decimal.
 */
public class EDACSTalkgroupFormatter extends AbstractIntegerFormatter
{
    public static final int TALKGROUP_DECIMAL_WIDTH = 5;
    public static final int TALKGROUP_HEXADECIMAL_WIDTH = 4;
    public static final int RADIO_DECIMAL_WIDTH = 7;
    public static final int RADIO_HEXADECIMAL_WIDTH = 5;

    /**
     * Formats the talkgroup identifier to the specified format and width.
     */
    public static String format(TalkgroupIdentifier identifier, IntegerFormat format, boolean fixedWidth)
    {
        if(format == IntegerFormat.FORMATTED && identifier instanceof EDACSStandardTalkgroup standard)
        {
            return standard.getAfs();
        }

        return format(identifier.getValue(), format, fixedWidth, TALKGROUP_DECIMAL_WIDTH, TALKGROUP_HEXADECIMAL_WIDTH);
    }

    /**
     * Formats the radio identifier to the specified format and width.
     */
    public static String format(RadioIdentifier identifier, IntegerFormat format, boolean fixedWidth)
    {
        return format(identifier.getValue(), format, fixedWidth, RADIO_DECIMAL_WIDTH, RADIO_HEXADECIMAL_WIDTH);
    }

    private static String format(int value, IntegerFormat format, boolean fixedWidth, int decimalWidth,
                                 int hexadecimalWidth)
    {
        switch(format)
        {
            case DECIMAL:
            case FORMATTED:
                return fixedWidth ? toDecimal(value, decimalWidth) : String.valueOf(value);
            case HEXADECIMAL:
                return fixedWidth ? toHex(value, hexadecimalWidth) : toHex(value);
            default:
                throw new IllegalArgumentException("Unrecognized integer format: " + format);
        }
    }

    @Override
    public String format(int value, IntegerFormat integerFormat)
    {
        return format(value, integerFormat, false, 0, 0);
    }
}
