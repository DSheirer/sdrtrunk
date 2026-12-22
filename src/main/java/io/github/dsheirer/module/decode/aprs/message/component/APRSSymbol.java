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

package io.github.dsheirer.module.decode.aprs.message.component;

import java.util.HashMap;
import java.util.Map;

/**
 * APRS map symbol
 * @param table '/' for the primary table, '\\' for the alternate table, otherwise an overlay character that's displayed
 * over the alternate table's symbol.
 * @param code of the symbol in the table
 */
public record APRSSymbol(char table, char code)
{
    private static final char PRIMARY_TABLE = '/';
    private static final Map<Character,String> PRIMARY = new HashMap<>();

    static
    {
        String[] descriptions = {"!Police", "#Digipeater", "$Phone", "%DX Cluster", "&HF Gateway", "'Small Aircraft",
            "(Mobile Satellite Station", ")Wheelchair", "*Snowmobile", "+Red Cross", ",Boy Scouts", "-House", ".X",
            "/Red Dot", ":Fire", ";Campground", "<Motorcycle", "=Railroad Engine", ">Car", "?File Server",
            "@Hurricane Prediction", "AAid Station", "BBBS", "CCanoe", "EEyeball", "FFarm Vehicle", "GGrid Square",
            "HHotel", "ITCP/IP", "KSchool", "LComputer User", "MMacAPRS", "NNTS Station", "OBalloon", "PPolice",
            "RRecreational Vehicle", "SSpace Shuttle", "TSSTV", "UBus", "VATV", "WNational Weather Service Site",
            "XHelicopter", "YYacht", "ZWinAPRS", "[Person", "\\Direction Finding", "]Post Office", "^Large Aircraft",
            "_Weather Station", "`Dish Antenna", "aAmbulance", "bBicycle", "cIncident Command Post", "dFire Department",
            "eHorse", "fFire Truck", "gGlider", "hHospital", "iIsland", "jJeep", "kTruck", "lLaptop", "mMic-E Repeater",
            "nNode", "oEmergency Operations Center", "pRover", "qGrid Square", "rRepeater", "sShip", "tTruck Stop",
            "uTruck (18 Wheeler)", "vVan", "wWater Station", "xxAPRS", "yYagi Antenna", "zShelter"};

        for(String description : descriptions)
        {
            PRIMARY.put(description.charAt(0), description.substring(1));
        }
    }

    /**
     * Indicates if the table and code are in the valid range.
     */
    public boolean isValid()
    {
        return (table == '/' || table == '\\' || (table >= 'A' && table <= 'Z') || (table >= '0' && table <= '9')) &&
            code >= '!' && code <= '~';
    }

    /**
     * Indicates if the station is a weather station, where the position is followed by weather data.
     */
    public boolean isWeatherStation()
    {
        return code == '_';
    }

    /**
     * Indicates if the symbol is for direction finding, where the course and speed are followed by a bearing.
     */
    public boolean isDirectionFinding()
    {
        return table == PRIMARY_TABLE && code == '\\';
    }

    /**
     * Indicates if the symbol is a hurricane or tropical storm, where the course and speed are followed by storm data.
     */
    public boolean isStorm()
    {
        return code == '@';
    }

    /**
     * Indicates if the symbol is an area object, where the data extension describes the shape.
     */
    public boolean isArea()
    {
        return table != PRIMARY_TABLE && code == 'l';
    }

    /**
     * Indicates if the symbol is a signpost, where the comment starts with up to three characters to show on the sign.
     */
    public boolean isSignpost()
    {
        return table != PRIMARY_TABLE && code == 'm';
    }

    @Override
    public String toString()
    {
        String description = table == PRIMARY_TABLE ? PRIMARY.get(code) : null;
        return description != null ? description : "" + table + code;
    }
}
