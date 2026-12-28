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

package io.github.dsheirer.source.tuner.pluto;

/**
 * Range from an IIO "_available" attribute, which has the form [minimum step maximum].
 * @param minimum value
 * @param step between values
 * @param maximum value
 */
public record IioRange(long minimum, long step, long maximum)
{
    /**
     * Parses an IIO range attribute value, such as "[70000000 1 6000000000]" or "[-3 1 71]".
     * @param value to parse, or null
     * @param fallback returned when the value isn't a range
     * @return parsed range, or the fallback
     */
    public static IioRange parse(String value, IioRange fallback)
    {
        if(value == null)
        {
            return fallback;
        }

        String trimmed = value.trim();

        if(!trimmed.startsWith("[") || !trimmed.endsWith("]"))
        {
            return fallback;
        }

        String[] parts = trimmed.substring(1, trimmed.length() - 1).trim().split("\\s+");

        if(parts.length != 3)
        {
            return fallback;
        }

        try
        {
            long minimum = (long)Double.parseDouble(parts[0]);
            long step = (long)Double.parseDouble(parts[1]);
            long maximum = (long)Double.parseDouble(parts[2]);
            return minimum <= maximum ? new IioRange(minimum, step, maximum) : fallback;
        }
        catch(NumberFormatException e)
        {
            return fallback;
        }
    }
}
