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

/**
 * APRS message types
 */
public enum APRSMessageType
{
    ACKNOWLEDGE("ACKNOWLEDGE"),
    AGRELO_BEARING("AGRELO BEARING"),
    ANNOUNCEMENT("ANNOUNCEMENT"),
    AX25("AX.25"),
    BULLETIN("BULLETIN"),
    DIRECTED_QUERY("DIRECTED QUERY"),
    GROUP_BULLETIN("GROUP BULLETIN"),
    INVALID_OR_TEST("INVALID/TEST DATA"),
    ITEM("ITEM"),
    MAIDENHEAD_BEACON("MAIDENHEAD BEACON"),
    MIC_E("MIC-E"),
    NMEA_GGA("GPS FIX (GGA)"),
    NMEA_GLL("GPS POSITION (GLL)"),
    NMEA_RMC("GPS NAVIGATION (RMC)"),
    NMEA_UNKNOWN("GPS (OTHER)"),
    NMEA_VTG("GPS VELOCITY (VTG)"),
    NMEA_WPL("GPS WAYPOINT (WPL)"),
    NWS_BULLETIN("NWS BULLETIN"),
    OBJECT("OBJECT"),
    PEET_BROS_WEATHER("PEET BROS U-II WEATHER"),
    POSITION("POSITION"),
    POSITION_TIMESTAMP("POSITION WITH TIMESTAMP"),
    POSITIONLESS_WEATHER("WEATHER"),
    QUERY("QUERY"),
    REJECT("REJECT"),
    RESERVED("RESERVED"),
    STATION_CAPABILITIES("STATION CAPABILITIES"),
    STATUS("STATUS"),
    TELEMETRY("TELEMETRY"),
    TELEMETRY_BIT_SENSE("TELEMETRY BIT SENSE"),
    TELEMETRY_COEFFICIENTS("TELEMETRY COEFFICIENTS"),
    TELEMETRY_PARAMETER_NAMES("TELEMETRY PARAMETER NAMES"),
    TELEMETRY_UNITS("TELEMETRY UNITS"),
    TEXT_MESSAGE("MESSAGE"),
    THIRD_PARTY("THIRD PARTY"),
    ULTIMETER_LOGGING_WEATHER("ULTIMETER WEATHER (LOGGING)"),
    ULTIMETER_PACKET_WEATHER("ULTIMETER WEATHER (PACKET)"),
    UNKNOWN("UNKNOWN"),
    USER_DEFINED("USER DEFINED");

    private final String mLabel;

    APRSMessageType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
