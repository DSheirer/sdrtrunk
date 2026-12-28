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

package io.github.dsheirer.module.decode.ysf.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import java.text.DecimalFormat;

/**
 * GPS position that Yaesu radios send in the radio data, encoded with the APRS Mic-E format: the latitude digits and
 * the north/south, longitude offset and east/west flags in the six destination address characters (octets 5 - 10),
 * followed by the longitude (octets 11 - 13) and the speed and course (octets 14 - 16).
 */
public class GPSPosition extends RadioData
{
    /**
     * Data format values (octets 1 - 2) of the short and long GPS position formats.
     */
    public static final int FORMAT_SHORT = 0x2262;
    public static final int FORMAT_LONG = 0x4764;
    private static final DecimalFormat DEGREES_FORMAT = new DecimalFormat("0.000000");

    private static final IntField RADIO_MODEL = IntField.length8(OCTET_4);
    private static final IntField LATITUDE_DEGREES_TENS = IntField.length8(OCTET_5);
    private static final IntField LATITUDE_DEGREES_UNITS = IntField.length8(OCTET_6);
    private static final IntField LATITUDE_MINUTES_TENS = IntField.length8(OCTET_7);
    private static final IntField LATITUDE_MINUTES_UNITS_NORTH = IntField.length8(OCTET_8);
    private static final IntField LATITUDE_HUNDREDTHS_TENS_LONGITUDE_OFFSET = IntField.length8(OCTET_9);
    private static final IntField LATITUDE_HUNDREDTHS_UNITS_WEST = IntField.length8(OCTET_10);
    private static final IntField LONGITUDE_DEGREES = IntField.length8(OCTET_11);
    private static final IntField LONGITUDE_MINUTES = IntField.length8(OCTET_12);
    private static final IntField LONGITUDE_HUNDREDTHS = IntField.length8(OCTET_13);
    private static final IntField SPEED = IntField.length8(OCTET_14);
    private static final IntField SPEED_COURSE = IntField.length8(OCTET_15);
    private static final IntField COURSE = IntField.length8(OCTET_16);
    private static final int MIC_E_OFFSET = 28;
    private static final double KNOTS_TO_KPH = 1.852;

    /**
     * Constructs an instance
     * @param message with the reassembled data unit octets
     * @param frameInformation from the final frame of the sequence
     * @param timestamp of the final frame
     */
    public GPSPosition(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp)
    {
        super(message, frameInformation, timestamp);
        setValid(isChecksumValid() && isPositionValid());
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.GPS_POSITION;
    }

    /**
     * Indicates if the radio data format is a GPS position.
     * @param dataFormat value from octets 1 - 2 of the radio data
     */
    public static boolean isGPSPosition(int dataFormat)
    {
        return dataFormat == FORMAT_SHORT || dataFormat == FORMAT_LONG;
    }

    /**
     * Indicates if this is the long GPS position format.
     */
    public boolean isLongFormat()
    {
        return getDataFormat() == FORMAT_LONG;
    }

    /**
     * Radio model code that sent the position, as transmitted
     */
    public int getRadioModelValue()
    {
        return getMessage().getInt(RADIO_MODEL);
    }

    /**
     * Radio model that sent the position
     */
    public YaesuRadioModel getRadioModel()
    {
        return YaesuRadioModel.fromValue(getMessage().getInt(RADIO_MODEL));
    }

    /**
     * Radio model code value
     */
    public int getRadioModelCode()
    {
        return getMessage().getInt(RADIO_MODEL);
    }

    /**
     * Mic-E digit value of a destination address character: 0-9, A-J (custom message bit) or P-Y (message bit / flag
     * set).  K, L and Z are position ambiguity spaces and decode as zero.
     * @return digit value or -1 if the character isn't a valid Mic-E digit.
     */
    private static int getDigit(int character)
    {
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
        else if(character == 'K' || character == 'L' || character == 'Z')
        {
            return 0;
        }

        return -1;
    }

    /**
     * Mic-E flag of a destination address character: set for P - Z.
     */
    private static boolean isFlagSet(int character)
    {
        return character >= 'P' && character <= 'Z';
    }

    /**
     * Indicates if all of the Mic-E characters decode to valid values.
     */
    public boolean isPositionValid()
    {
        if(getOctetLength() < 17)
        {
            return false;
        }

        IntField[] latitude = {LATITUDE_DEGREES_TENS, LATITUDE_DEGREES_UNITS, LATITUDE_MINUTES_TENS,
            LATITUDE_MINUTES_UNITS_NORTH, LATITUDE_HUNDREDTHS_TENS_LONGITUDE_OFFSET, LATITUDE_HUNDREDTHS_UNITS_WEST};

        for(IntField field : latitude)
        {
            if(getDigit(getMessage().getInt(field)) < 0)
            {
                return false;
            }
        }

        double latitudeValue = Math.abs(getLatitude());
        double longitudeValue = Math.abs(getLongitude());
        return latitudeValue <= 90.0 && longitudeValue <= 180.0;
    }

    /**
     * Latitude in decimal degrees, positive north.
     */
    public double getLatitude()
    {
        int degrees = getDigit(getMessage().getInt(LATITUDE_DEGREES_TENS)) * 10 +
            getDigit(getMessage().getInt(LATITUDE_DEGREES_UNITS));
        int minutes = getDigit(getMessage().getInt(LATITUDE_MINUTES_TENS)) * 10 +
            getDigit(getMessage().getInt(LATITUDE_MINUTES_UNITS_NORTH));
        int hundredths = getDigit(getMessage().getInt(LATITUDE_HUNDREDTHS_TENS_LONGITUDE_OFFSET)) * 10 +
            getDigit(getMessage().getInt(LATITUDE_HUNDREDTHS_UNITS_WEST));
        double latitude = degrees + (minutes + hundredths / 100.0) / 60.0;
        return isFlagSet(getMessage().getInt(LATITUDE_MINUTES_UNITS_NORTH)) ? latitude : -latitude;
    }

    /**
     * Longitude in decimal degrees, positive east.
     */
    public double getLongitude()
    {
        int degrees = getMessage().getInt(LONGITUDE_DEGREES) - MIC_E_OFFSET;

        if(isFlagSet(getMessage().getInt(LATITUDE_HUNDREDTHS_TENS_LONGITUDE_OFFSET)))
        {
            degrees += 100;
        }

        if(degrees >= 180 && degrees <= 189)
        {
            degrees -= 80;
        }
        else if(degrees >= 190 && degrees <= 199)
        {
            degrees -= 190;
        }

        int minutes = getMessage().getInt(LONGITUDE_MINUTES) - MIC_E_OFFSET;

        if(minutes >= 60)
        {
            minutes -= 60;
        }

        int hundredths = getMessage().getInt(LONGITUDE_HUNDREDTHS) - MIC_E_OFFSET;
        double longitude = degrees + (minutes + hundredths / 100.0) / 60.0;
        return isFlagSet(getMessage().getInt(LATITUDE_HUNDREDTHS_UNITS_WEST)) ? -longitude : longitude;
    }

    /**
     * Speed in knots
     */
    public int getSpeedKnots()
    {
        int speed = (getMessage().getInt(SPEED) - MIC_E_OFFSET) * 10 +
            (getMessage().getInt(SPEED_COURSE) - MIC_E_OFFSET) / 10;
        return speed >= 800 ? speed - 800 : speed;
    }

    /**
     * Speed in kilometers per hour
     */
    public double getSpeed()
    {
        return getSpeedKnots() * KNOTS_TO_KPH;
    }

    /**
     * Course (heading) in degrees relative to true north.
     */
    public int getHeading()
    {
        int course = ((getMessage().getInt(SPEED_COURSE) - MIC_E_OFFSET) % 10) * 100 +
            (getMessage().getInt(COURSE) - MIC_E_OFFSET);
        return course >= 400 ? course - 400 : course;
    }

    /**
     * Position for plotting on the map
     */
    public GeoPosition getLocation()
    {
        return new GeoPosition(getLatitude(), getLongitude());
    }

    /**
     * Location formatted to 6 decimal places
     */
    public String getLocationFormatted()
    {
        return DEGREES_FORMAT.format(getLatitude()) + " " + DEGREES_FORMAT.format(getLongitude());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append("GPS POSITION ").append(getLocationFormatted());
        sb.append(" HDG:").append(getHeading());
        sb.append(" SPEED:").append(getSpeedKnots()).append("KTS");
        sb.append(" RADIO:").append(getRadioModel());

        if(getRadioModel() == YaesuRadioModel.UNKNOWN)
        {
            sb.append(String.format(" (0x%02X)", getRadioModelCode()));
        }

        return sb.toString();
    }
}
