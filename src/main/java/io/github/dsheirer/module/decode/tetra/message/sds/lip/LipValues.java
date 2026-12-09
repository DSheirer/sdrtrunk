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

package io.github.dsheirer.module.decode.tetra.message.sds.lip;

import java.util.Locale;

/**
 * Information element value decoding for the TETRA location information protocol (ETSI TS 100 392-18-1 clause 6.3).
 */
public final class LipValues
{
    /**
     * Horizontal or vertical velocity value for a speed that is not known
     */
    public static final int VELOCITY_NOT_KNOWN = 127;

    /**
     * Position error value for a position error that is not known (ie the MS failed to acquire a location)
     */
    public static final int POSITION_ERROR_NOT_KNOWN = 7;

    private static final String[] TIME_ELAPSED = {"<5 SEC", "<5 MIN", "<30 MIN", "UNKNOWN"};
    private static final String[] POSITION_ERROR = {"<2 M", "<20 M", "<200 M", "<2 KM", "<20 KM", "<=200 KM",
        ">200 KM", "UNKNOWN"};
    private static final String[] VELOCITY_UNCERTAINTY = {"<1.5 KM/H", "<3 KM/H", "<6 KM/H", "<12 KM/H", "<24 KM/H",
        "<48 KM/H", "<96 KM/H", "BEST EFFORT"};
    private static final String[] ALTITUDE_ACCURACY = {"<1 M", "<2 M", "<5 M", "<15 M", "<50 M", "<150 M", "<300 M",
        "BEST EFFORT"};
    private static final String[] CONFIDENCE = {"50%", "68%", "80%", "90%", "95%", "99%", "99.9%", "UNKNOWN"};
    private static final String[] ADDRESS_TYPE = {"NONE", "SSI", "SSI+MNI", "IPV4", "IPV6", "RESERVED 5",
        "RESERVED 6", "RESERVED 7", "EXTERNAL NUMBER", "SSI+EXTERNAL NUMBER", "SSI+MNI+EXTERNAL NUMBER",
        "NAME SERVER", "NAME", "RESERVED 13", "RESERVED 14", "RESERVED 15"};
    private static final String[] REASON_FOR_SENDING = {"POWER ON", "POWER OFF", "EMERGENCY",
        "PUSH TO TALK", "STATUS", "TRANSMIT INHIBIT ON", "TRANSMIT INHIBIT OFF", "SYSTEM ACCESS (TMO ON)",
        "DMO ON", "ENTER SERVICE", "SERVICE LOSS", "CELL RESELECTION", "LOW BATTERY", "CAR KIT CONNECTED",
        "CAR KIT DISCONNECTED", "TRANSFER INITIALIZATION CONFIGURATION REQUEST", "ARRIVAL AT DESTINATION",
        "ARRIVAL AT DEFINED LOCATION", "APPROACHING DEFINED LOCATION", "SDS TYPE-1 ENTERED",
        "USER APPLICATION INITIATED", "LOST LOCATION ABILITY", "REGAINED LOCATION ABILITY", "LEAVING POINT",
        "AMBIENCE LISTENING CALL", "START OF TEMPORARY REPORTING", "RETURN TO NORMAL REPORTING",
        "CALL SETUP TYPE 1", "CALL SETUP TYPE 2", "POSITIONING DEVICE ON", "POSITIONING DEVICE OFF"};
    private static final String[] RESULT_CODE = {"SUCCESS", "SYSTEM FAILURE", "UNSPECIFIED ERROR",
        "UNAUTHORIZED APPLICATION", "UNKNOWN SUBSCRIBER", "ABSENT SUBSCRIBER", "CONGESTION IN PROVIDER",
        "CONGESTION IN MOBILE NETWORK", "UNSUPPORTED VERSION", "INSUFFICIENT RESOURCE", "SYNTAX ERROR",
        "PROTOCOL ELEMENT NOT SUPPORTED", "SERVICE NOT SUPPORTED", "PROTOCOL ELEMENT VALUE NOT SUPPORTED",
        "TYPE OF INFORMATION NOT CURRENTLY AVAILABLE", "REQUIRED ACCURACY NOT ACHIEVED", "RESERVED 16",
        "REPORTING WILL STOP", "TIME EXPIRED", "DISALLOWED BY LOCAL REGULATIONS", "RESERVED 20", "NO SUCH REQUEST",
        "USER DISABLED LOCATION REPORTING", "PARAMETER VALUES MODIFIED", "ACCEPTED",
        "ACCEPTED WITH MODIFICATIONS", "TRIGGERS NOT SUPPORTED", "REPORT COMPLETE", "BACKLOG TRIGGER SET EMPTY"};

    private LipValues()
    {
    }

    /**
     * Latitude in degrees from the 24-bit two's complement value in units of 180/2^24 degrees (clause 6.3.30)
     */
    public static double latitude(int value)
    {
        return signed(value, 24) * 180.0 / (1 << 24);
    }

    /**
     * Longitude in degrees from the 25-bit two's complement value in units of 360/2^25 degrees (clause 6.3.50)
     */
    public static double longitude(int value)
    {
        return signed(value, 25) * 360.0 / (1 << 25);
    }

    private static int signed(int value, int width)
    {
        return (value << (32 - width)) >> (32 - width);
    }

    /**
     * Horizontal or vertical speed in km/h (clauses 6.3.17 and 6.3.91): 1 km/h steps to 28 km/h and 3.8% steps
     * above.  Value 126 is more than 1043 km/h.
     * @return speed or null for value 127 (not known)
     */
    public static Double velocity(int value)
    {
        if(value == VELOCITY_NOT_KNOWN)
        {
            return null;
        }

        return value <= 28 ? value : 16.0 * Math.pow(1.038, value - 13);
    }

    public static String velocityLabel(int value)
    {
        if(value == VELOCITY_NOT_KNOWN)
        {
            return "UNKNOWN";
        }
        else if(value == 126)
        {
            return ">1043 KM/H";
        }

        return format(velocity(value)) + " KM/H";
    }

    /**
     * Direction of travel in degrees for the 4-bit value in 22.5 degree steps (clause 6.3.5).  Value 15 (337.5
     * degrees) also means not known.
     */
    public static double direction(int value)
    {
        return value * 22.5;
    }

    /**
     * Angle in degrees clockwise from north for the 8-bit value (clause 6.3.3)
     */
    public static double angle(int value)
    {
        return value * 360.0 / 256.0;
    }

    /**
     * Horizontal position accuracy or uncertainty (clause 6.3.14): less than 2 x 1.2^(K + 5) - 4 metres
     */
    public static String horizontalAccuracy(int value)
    {
        if(value == 63)
        {
            return "BEST EFFORT";
        }

        double metres = 2.0 * Math.pow(1.2, value + 5) - 4.0;
        return metres < 1000.0 ? "<" + format(metres) + " M" : "<" + format(metres / 1000.0) + " KM";
    }

    /**
     * Location altitude (clause 6.3.31) from the 1-bit type and 11-bit altitude value
     * @return altitude in metres or null for the reserved value 0
     */
    public static Integer altitude(int value)
    {
        if(value <= 0)
        {
            return null;
        }
        else if(value <= 1201)
        {
            return value - 201;
        }
        else if(value <= 1926)
        {
            return 1000 + (value - 1201) * 2;
        }

        return 2450 + (value - 1926) * 75;
    }

    public static String altitudeLabel(int type, int value)
    {
        Integer altitude = altitude(value);
        String label = altitude == null ? "RESERVED" : (value == 2047 ? ">=" : "") + altitude + " M";
        return label + (type == 1 ? " USER DEFINED" : "");
    }

    public static String timeElapsed(int value)
    {
        return TIME_ELAPSED[value & 3];
    }

    public static String positionError(int value)
    {
        return POSITION_ERROR[value & 7];
    }

    public static String velocityUncertainty(int value)
    {
        return VELOCITY_UNCERTAINTY[value & 7];
    }

    public static String altitudeAccuracy(int value)
    {
        return ALTITUDE_ACCURACY[value & 7];
    }

    public static String confidence(int value)
    {
        return CONFIDENCE[value & 7];
    }

    public static String addressType(int value)
    {
        return ADDRESS_TYPE[value & 15];
    }

    /**
     * Reason for sending (clause 6.3.64)
     */
    public static String reasonForSending(int value)
    {
        if(value < REASON_FOR_SENDING.length)
        {
            return REASON_FOR_SENDING[value];
        }

        return switch(value)
        {
            case 32 -> "IMMEDIATE LOCATION REQUEST RESPONSE";
            case 129 -> "MAXIMUM REPORTING INTERVAL EXCEEDED";
            case 130 -> "MAXIMUM REPORTING DISTANCE TRAVELLED";
            default -> "RESERVED " + value;
        };
    }

    /**
     * Result code (clause 6.3.68)
     */
    public static String resultCode(int value)
    {
        if(value < RESULT_CODE.length)
        {
            return RESULT_CODE[value];
        }

        return switch(value)
        {
            case 81 -> "POSITION METHOD FAILURE";
            case 200 -> "INSUFFICIENT POSITIONING ENTITIES";
            case 201 -> "BAD POSITIONING ENTITY GEOMETRY";
            default -> "RESERVED " + value;
        };
    }

    /**
     * Formats a value with up to one decimal place
     */
    static String format(double value)
    {
        return value == Math.rint(value) ? String.valueOf((long)value) : String.format(Locale.US, "%.1f", value);
    }

    /**
     * Formats a coordinate in degrees with 5 decimal places (about 1 metre)
     */
    static String coordinate(double degrees)
    {
        return String.format(Locale.US, "%.5f", degrees);
    }
}
