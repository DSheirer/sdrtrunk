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

package io.github.dsheirer.module.decode.dpmr.message;

/**
 * Call timer tokens (clause 5.5.5, table 5.50).
 */
public class CallTimer
{
    private CallTimer()
    {
        //Static utility class
    }

    /**
     * Formats the call timer token as a duration.
     * @param token 6-bit call timer value
     * @return formatted duration
     */
    public static String format(int token)
    {
        if(token == 0)
        {
            return "INTERNAL";
        }
        else if(token >= 63)
        {
            return "INFINITE";
        }

        int seconds;

        if(token <= 10)
        {
            seconds = token;
        }
        else if(token <= 20)
        {
            seconds = 15 + (token - 11) * 5;
        }
        else if(token <= 28)
        {
            seconds = 75 + (token - 21) * 15;
        }
        else if(token <= 40)
        {
            seconds = 210 + (token - 29) * 30;
        }
        else if(token <= 51)
        {
            seconds = 600 + (token - 41) * 60;
        }
        else
        {
            seconds = 1500 + (token - 52) * 300;
        }

        return seconds < 60 ? seconds + "s" : (seconds / 60) + "m" + (seconds % 60 == 0 ? "" : (seconds % 60) + "s");
    }

    /**
     * Day of week (table 5.58), or '--' when not broadcast.
     */
    public static String getDayOfWeek(int value)
    {
        return switch(value)
        {
            case 1 -> "SUN";
            case 2 -> "MON";
            case 3 -> "TUE";
            case 4 -> "WED";
            case 5 -> "THU";
            case 6 -> "FRI";
            case 7 -> "SAT";
            default -> "--";
        };
    }
}
