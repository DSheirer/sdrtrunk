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
 * dPMR message types.  Each message type has its own message parser class.
 */
public enum DPMRMessageType
{
    ACKNOWLEDGEMENT("ACKNOWLEDGEMENT"),
    AHOY("AHOY"),
    AMBIENCE_LISTENING("AMBIENCE LISTENING"),
    APPENDED_DATA("APPENDED DATA"),
    BROADCAST_ALOHA("BROADCAST ALOHA"),
    BROADCAST_ANNOUNCEMENT("BROADCAST ANNOUNCEMENT"),
    BROADCAST_CALL_TIMERS("BROADCAST CALL TIMERS"),
    BROADCAST_GOTO_CHANNEL("BROADCAST GOTO CHANNEL"),
    BROADCAST_MASS_REGISTRATION("BROADCAST MASS REGISTRATION"),
    BROADCAST_MOVE("BROADCAST MOVE"),
    BROADCAST_REAL_TIME("BROADCAST REAL TIME"),
    BROADCAST_VOTE_NOW("BROADCAST VOTE NOW"),
    BS_ACCESS("BS ACCESS"),
    BS_COMMAND("BS COMMAND"),
    CALL_DIVERSION("CALL DIVERSION"),
    COMMUNICATIONS_START("COMMUNICATIONS START"),
    CONNECTION_REQUEST("CONNECTION REQUEST"),
    CONTROL_CHANNEL("CONTROL CHANNEL"),
    DATA_PAYLOAD("DATA PAYLOAD"),
    DISCONNECT_REQUEST("DISCONNECT REQUEST"),
    END("END"),
    GUARD("GUARD"),
    IDLE("IDLE"),
    NMEA_LOCATION("NMEA LOCATION"),
    PACKET_DATA("PACKET DATA"),
    PACKET_DATA_HEADER("PACKET DATA HEADER"),
    PRESERVATION("PRESERVATION"),
    RANDOM_ACCESS_REQUEST("RANDOM ACCESS REQUEST"),
    REPEAT_LAST_ACK("REPEAT LAST ACK"),
    SHORT_DATA("SHORT DATA"),
    SHORT_DATA_DELIVERY("SHORT DATA DELIVERY"),
    SLOW_DATA("SLOW DATA"),
    STATUS_DELIVERY("STATUS DELIVERY"),
    STATUS_POLLING_REQUEST("STATUS POLLING REQUEST"),
    STATUS_POLLING_RESPONSE("STATUS POLLING RESPONSE"),
    SYSCAST_CALLING_PARTY("SYSCAST CALLING PARTY"),
    SYSCAST_CALL_TIMER("SYSCAST CALL TIMER"),
    SYSCAST_FRAME_COUNTER("SYSCAST FRAME COUNTER"),
    SYSCAST_REAL_TIME("SYSCAST REAL TIME"),
    SYSCAST_SYSTEM_IDENTITY("SYSCAST SYSTEM IDENTITY"),
    SYSCAST_UNKNOWN("SYSCAST UNKNOWN"),
    SYSTEM_DELIVERY("SYSTEM DELIVERY"),
    SYSTEM_REQUEST("SYSTEM REQUEST"),
    SYSTEM_REQUEST_ACKNOWLEDGEMENT("SYSTEM REQUEST ACK"),
    UDT_HEADER("UDT HEADER"),
    VOICE("VOICE"),
    UNKNOWN("UNKNOWN");

    private final String mLabel;

    DPMRMessageType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
