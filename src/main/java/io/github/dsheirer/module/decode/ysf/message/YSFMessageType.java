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

package io.github.dsheirer.module.decode.ysf.message;

/**
 * YSF message types.  Each message type has its own message parser class.
 */
public enum YSFMessageType
{
    CALLSIGN_DATA_1("CALLSIGN DATA 1"),
    CALLSIGN_DATA_2("CALLSIGN DATA 2"),
    CALLSIGN_DATA_3("CALLSIGN DATA 3"),
    DESTINATION("DESTINATION"),
    SOURCE("SOURCE"),
    DOWNLINK("DOWNLINK"),
    UPLINK("UPLINK"),
    REMARKS_1_2("REMARKS 1-2"),
    REMARKS_3_4("REMARKS 3-4"),
    DATA_UNIT("DATA UNIT"),
    VOICE_VD_MODE_1("VOICE V/D MODE 1"),
    VOICE_VD_MODE_2("VOICE V/D MODE 2"),
    VOICE_FULL_RATE("VOICE FULL RATE"),
    GPS_POSITION("GPS POSITION"),
    RADIO_DATA("RADIO DATA"),
    UNKNOWN("UNKNOWN");

    private final String mLabel;

    YSFMessageType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
