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

package io.github.dsheirer.module.decode.moto.type;

/**
 * Motorola Type II control channel message types.
 */
public enum MotorolaTypeIIMessageType
{
    AFFILIATION("Affiliation"),
    ALTERNATE_CONTROL_CHANNEL("Alternate Control Channel"),
    AMSS("AMSS"),
    ANALOG_GROUP_GRANT("Analog Group Grant"),
    ANALOG_PRIVATE_CALL("Analog Private Call"),
    CALL_ALERT("Call Alert"),
    CALL_ALERT_ACKNOWLEDGE("Call Alert Acknowledge"),
    CONTROL_CHANNEL("Control Channel"),
    CONTROL_CHANNEL_BROADCAST("Control Channel Broadcast"),
    DATE_TIME("Date Time"),
    DEAFFILIATION("Deaffiliation"),
    DIAGNOSTIC("Diagnostic"),
    DIGITAL_GROUP_GRANT("Digital Group Grant"),
    DIGITAL_PRIVATE_CALL("Digital Private Call"),
    DYNAMIC_REGROUP("Dynamic Regroup"),
    EMERGENCY_BUSY_QUEUED("Emergency Busy Queued"),
    EMERGENCY_PTT("Emergency PTT"),
    EXTENDED_FUNCTION("Extended Function"),
    GROUP_BUSY_QUEUED("Group Busy Queued"),
    GROUP_EXTENDED_FUNCTION("Group Extended Function"),
    GROUP_UPDATE("Group Update"),
    INTERCONNECT_CALL("Interconnect Call"),
    INTERCONNECT_REJECT("Interconnect Reject"),
    NETWORK_STATUS("Network Status"),
    OMNILINK_TRESPASS("OmniLink Trespass"),
    PATCH("Patch"),
    PATCH_CANCEL("Patch Cancel"),
    PREDEFINED_MESSAGE("Predefined Message"),
    PRIVATE_CALL_BUSY_QUEUED("Private Call Busy Queued"),
    PRIVATE_CALL_RING("Private Call Ring"),
    RADIO_CHECK("Radio Check"),
    ROAMING("Roaming"),
    SEND_AFFILIATION_REQUEST("Send Affiliation Request"),
    STATUS("Status"),
    STATUS_ACKNOWLEDGE("Status Acknowledge"),
    SYSTEM_ID("System ID"),
    SYSTEM_INFORMATION("System Information"),
    SYSTEM_STATUS("System Status"),
    UNKNOWN("Unknown Command");

    private final String mLabel;

    MotorolaTypeIIMessageType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
