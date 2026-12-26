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


package io.github.dsheirer.module.decode.tetra.message.sds;

import java.util.Locale;

/**
 * Position from NMEA 0183 sentences carried by the simple location system and the location system protocols (EN 300
 * 392-2 clauses 29.5.5 and 29.5.6, coding scheme 0).  Recognizes the RMC, GGA and GLL sentences from any talker and
 * rejects a sentence whose checksum doesn't match or that reports no fix.
 */
public record NmeaPosition(double latitude, double longitude, Double speed, Double heading)
{
    private static final double KNOTS_TO_KMH = 1.852;

    /**
     * Parses the first sentence in the text that has a position fix
     * @return position or null
     */
    public static NmeaPosition parse(String text)
    {
        if(text == null)
        {
            return null;
        }

        for(String sentence : text.split("[\\r\\n]+|(?=\\$)"))
        {
            NmeaPosition position = parseSentence(sentence.trim());

            if(position != null)
            {
                return position;
            }
        }

        return null;
    }

    private static NmeaPosition parseSentence(String sentence)
    {
        if(sentence.length() < 7 || (sentence.charAt(0) != '$' && sentence.charAt(0) != '!'))
        {
            return null;
        }

        String body = sentence.substring(1);
        int star = body.indexOf('*');

        if(star >= 0)
        {
            if(!checksumMatches(body.substring(0, star), body.substring(star + 1)))
            {
                return null;
            }

            body = body.substring(0, star);
        }

        String[] fields = body.split(",", -1);

        if(fields[0].length() < 5)
        {
            return null;
        }

        try
        {
            return switch(fields[0].substring(fields[0].length() - 3))
            {
                case "RMC" -> fields.length > 8 && "A".equals(fields[2]) ?
                    position(fields, 3, speed(fields[7]), number(fields[8])) : null;
                case "GGA" -> fields.length > 6 && !fields[6].isEmpty() && !"0".equals(fields[6]) ?
                    position(fields, 2, null, null) : null;
                case "GLL" -> fields.length > 4 && (fields.length < 7 || "A".equals(fields[6])) ?
                    position(fields, 1, null, null) : null;
                default -> null;
            };
        }
        catch(NumberFormatException e)
        {
            return null;
        }
    }

    private static boolean checksumMatches(String body, String checksum)
    {
        if(checksum.length() < 2)
        {
            return false;
        }

        int sum = 0;

        for(int x = 0; x < body.length(); x++)
        {
            sum ^= body.charAt(x);
        }

        try
        {
            return sum == Integer.parseInt(checksum.substring(0, 2), 16);
        }
        catch(NumberFormatException e)
        {
            return false;
        }
    }

    /**
     * Position from the latitude (ddmm.mmmm), N/S, longitude (dddmm.mmmm) and E/W fields at the index
     */
    private static NmeaPosition position(String[] fields, int index, Double speed, Double heading)
    {
        if(fields.length < index + 4 || fields[index].isEmpty() || fields[index + 2].isEmpty())
        {
            return null;
        }

        double latitude = degrees(fields[index], 2) * ("S".equals(fields[index + 1]) ? -1 : 1);
        double longitude = degrees(fields[index + 2], 3) * ("W".equals(fields[index + 3]) ? -1 : 1);

        if(Math.abs(latitude) > 90 || Math.abs(longitude) > 180)
        {
            return null;
        }

        return new NmeaPosition(latitude, longitude, speed, heading);
    }

    private static double degrees(String value, int degreeDigits)
    {
        double degrees = Double.parseDouble(value.substring(0, degreeDigits));
        double minutes = Double.parseDouble(value.substring(degreeDigits));
        return degrees + minutes / 60.0;
    }

    private static Double speed(String knots)
    {
        Double value = number(knots);
        return value != null ? value * KNOTS_TO_KMH : null;
    }

    private static Double number(String value)
    {
        return value == null || value.isEmpty() ? null : Double.parseDouble(value);
    }

    /**
     * Summary for a decode event
     */
    public String summary(String label)
    {
        StringBuilder sb = new StringBuilder(label);
        sb.append(String.format(Locale.US, " %.5f %.5f", latitude, longitude));

        if(speed != null)
        {
            sb.append(String.format(Locale.US, " SPEED:%.1f KM/H", speed));
        }

        if(heading != null)
        {
            sb.append(String.format(Locale.US, " HEADING:%.1f", heading));
        }

        return sb.toString();
    }
}
