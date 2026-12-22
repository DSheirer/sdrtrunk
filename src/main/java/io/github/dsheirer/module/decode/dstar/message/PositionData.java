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

package io.github.dsheirer.module.decode.dstar.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.dstar.coding.DSTARChannelCoding;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Line of text from the GPS slow data: an NMEA sentence ($GPRMC, $GPGGA, etc.), the station line that radios send with
 * them, or a D-PRS (APRS format) report that starts with $$CRC.
 */
public class PositionData extends DSTARMessage
{
    private static final String DPRS_PREFIX = "$$CRC";
    private static final int DPRS_CONTENT = 10;

    /**
     * Latitude and longitude in degrees and decimal minutes.  NMEA separates the hemispheres with a comma and APRS
     * separates the latitude and longitude with a symbol table character.
     */
    private static final Pattern POSITION = Pattern.compile(
        "(\\d{2})(\\d{2}\\.\\d{2,6}),?([NS]).(\\d{3})(\\d{2}\\.\\d{2,6}),?([EW])");
    private static final Pattern NMEA = Pattern.compile("\\$(.*)\\*([0-9A-Fa-f]{2})\\s*");
    private final String mText;
    private GeoPosition mLocation;

    /**
     * Constructs an instance
     * @param line characters, without the carriage return that ends the line
     * @param timestamp of the end of the line
     */
    public PositionData(byte[] line, long timestamp)
    {
        super(CorrectedBinaryMessage.from(line, ByteOrder.LITTLE_ENDIAN), timestamp, isValid(line));
        mText = toText(line, 0, line.length).strip();

        if(isValid() && hasFix(mText))
        {
            Matcher matcher = POSITION.matcher(mText);

            if(matcher.find())
            {
                double latitude = getDegrees(matcher.group(1), matcher.group(2), "S".equals(matcher.group(3)));
                double longitude = getDegrees(matcher.group(4), matcher.group(5), "W".equals(matcher.group(6)));

                if(Math.abs(latitude) <= 90.0 && Math.abs(longitude) <= 180.0)
                {
                    mLocation = new GeoPosition(latitude, longitude);
                }
            }
        }
    }

    private static double getDegrees(String degrees, String minutes, boolean negative)
    {
        double value = Integer.parseInt(degrees) + Double.parseDouble(minutes) / 60.0;
        return negative ? -value : value;
    }

    /**
     * Checks the D-PRS CRC or the NMEA checksum.  The station line can have a checksum in another format and has no
     * position, so it isn't checked.
     */
    private static boolean isValid(byte[] line)
    {
        String text = new String(line, StandardCharsets.ISO_8859_1);

        if(text.startsWith(DPRS_PREFIX))
        {
            if(text.length() <= DPRS_CONTENT)
            {
                return false;
            }

            //The CRC covers the content after the comma and the carriage return
            byte[] content = (text.substring(DPRS_CONTENT) + "\r").getBytes(StandardCharsets.ISO_8859_1);
            return text.substring(DPRS_PREFIX.length(), DPRS_CONTENT - 1).equalsIgnoreCase(
                String.format("%04X", DSTARChannelCoding.getCRC(content, 0, content.length)));
        }

        if(text.startsWith("$"))
        {
            Matcher matcher = NMEA.matcher(text);

            if(!matcher.matches())
            {
                return false;
            }

            int checksum = matcher.group(1).chars().reduce(0, (a, b) -> a ^ b);
            return checksum == Integer.parseInt(matcher.group(2), 16);
        }

        return true;
    }

    /**
     * Indicates if the line isn't an NMEA sentence that reports that the receiver has no position fix.
     */
    private static boolean hasFix(String text)
    {
        String[] fields = text.split(",", -1);

        if(fields[0].endsWith("RMC"))
        {
            return fields.length > 2 && fields[2].equals("A");
        }

        if(fields[0].endsWith("GGA"))
        {
            return fields.length > 6 && !fields[6].isEmpty() && !fields[6].equals("0");
        }

        return text.startsWith("$");
    }

    @Override
    public DSTARMessageType getMessageType()
    {
        return DSTARMessageType.POSITION;
    }

    /**
     * Text of the line
     */
    public String getText()
    {
        return mText;
    }

    /**
     * Indicates if the line has a position that passed its checksum
     */
    public boolean hasLocation()
    {
        return mLocation != null;
    }

    /**
     * Position or null
     */
    public GeoPosition getLocation()
    {
        return mLocation;
    }

    @Override
    public String toString()
    {
        return (isValid() ? "" : "[CHECKSUM-ERROR] ") + "GPS:" + mText;
    }
}
