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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;
import java.util.HashMap;
import java.util.Map;

/**
 * TSDU operation codes (CODOP) per PAS 0001-3-2 5.1.
 */
public enum TsduType
{
    D_REJECT(0x08, TetrapolMessageType.OTHER, "REJECT"),
    D_REFUSAL(0x09, TetrapolMessageType.OTHER, "REFUSAL"),
    D_END(0x0A, TetrapolMessageType.OTHER, "END"),
    D_BACK_CCH(0x0B, TetrapolMessageType.CHANNEL_CONTROL, "BACK TO CONTROL CHANNEL"),
    D_RELEASE(0x0C, TetrapolMessageType.OTHER, "RELEASE"),
    U_ABORT(0x0D, TetrapolMessageType.OTHER, "ABORT"),
    U_TERMINATE(0x0E, TetrapolMessageType.OTHER, "TERMINATE"),
    D_HOOK_ON_INVITATION(0x0F, TetrapolMessageType.INDIVIDUAL_CALL, "HOOK ON INVITATION"),
    D_RETURN(0x10, TetrapolMessageType.CHANNEL_CONTROL, "RETURN"),
    U_EVENT_REPORT(0x11, TetrapolMessageType.OTHER, "EVENT REPORT"),
    D_CALL_WAITING(0x12, TetrapolMessageType.INDIVIDUAL_CALL, "CALL WAITING"),
    D_AUTHENTICATION(0x13, TetrapolMessageType.SECURITY, "AUTHENTICATION"),
    U_AUTHENTICATION(0x14, TetrapolMessageType.SECURITY, "AUTHENTICATION"),
    D_AUTHORISATION(0x16, TetrapolMessageType.SECURITY, "AUTHORISATION"),
    U_ERROR_REPORT(0x17, TetrapolMessageType.OTHER, "ERROR REPORT"),
    D_CHANNEL_INIT(0x18, TetrapolMessageType.CHANNEL_CONTROL, "CHANNEL INITIALIZATION"),
    U_REGISTRATION_REQ(0x20, TetrapolMessageType.REGISTRATION, "REGISTRATION REQUEST"),
    D_REGISTRATION_NAK(0x21, TetrapolMessageType.REGISTRATION, "REGISTRATION NACK"),
    D_REGISTRATION_ACK(0x22, TetrapolMessageType.REGISTRATION, "REGISTRATION ACK"),
    D_FORCED_REGISTRATION(0x23, TetrapolMessageType.REGISTRATION, "FORCED REGISTRATION"),
    U_LOCATION_ACTIVITY(0x24, TetrapolMessageType.REGISTRATION, "LOCATION ACTIVITY"),
    D_LOCATION_ACTIVITY_ACK(0x25, TetrapolMessageType.REGISTRATION, "LOCATION ACTIVITY ACK"),
    U_PERIODIC_ACCESS_SUBSCRIPTION_RQ(0x27, TetrapolMessageType.REGISTRATION, "PERIODIC ACCESS SUBSCRIPTION REQUEST"),
    D_PERIODIC_ACCESS_SUBSCRIPTION_ACK(0x28, TetrapolMessageType.REGISTRATION, "PERIODIC ACCESS SUBSCRIPTION ACK"),
    D_PERIODIC_ACCESS_SUBSCRIPTION_NACK(0x29, TetrapolMessageType.REGISTRATION, "PERIODIC ACCESS SUBSCRIPTION NACK"),
    U_CALL_SETUP(0x30, TetrapolMessageType.INDIVIDUAL_CALL, "CALL SETUP"),
    D_CALL_ALERT(0x31, TetrapolMessageType.INDIVIDUAL_CALL, "CALL ALERT"),
    D_CALL_SETUP(0x32, TetrapolMessageType.INDIVIDUAL_CALL, "CALL SETUP"),
    U_CALL_ANSWER(0x33, TetrapolMessageType.INDIVIDUAL_CALL, "CALL ANSWER"),
    D_CALL_CONNECT(0x34, TetrapolMessageType.INDIVIDUAL_CALL, "CALL CONNECT"),
    D_CALL_SWITCH(0x35, TetrapolMessageType.INDIVIDUAL_CALL, "CALL SWITCH"),
    U_CALL_INTRUSION_PC(0x36, TetrapolMessageType.INDIVIDUAL_CALL, "CALL INTRUSION PRIVATE CALL"),
    U_CALL_INTRUSION_OCH(0x37, TetrapolMessageType.GROUP_CALL, "CALL INTRUSION OPEN CHANNEL"),
    D_TRANSFER_NAK(0x39, TetrapolMessageType.INDIVIDUAL_CALL, "TRANSFER NACK"),
    U_TRANSFER_REQ(0x3A, TetrapolMessageType.INDIVIDUAL_CALL, "TRANSFER REQUEST"),
    U_CALL_INTRUSION_ECH(0x3B, TetrapolMessageType.EMERGENCY, "CALL INTRUSION EMERGENCY CHANNEL"),
    U_CALL_RELEASE(0x3C, TetrapolMessageType.INDIVIDUAL_CALL, "CALL RELEASE"),
    U_CALL_CONNECT(0x3D, TetrapolMessageType.INDIVIDUAL_CALL, "CALL CONNECT"),
    D_CALL_START(0x3E, TetrapolMessageType.INDIVIDUAL_CALL, "CALL START"),
    D_FUNCTIONAL_SHORT_DATA(0x42, TetrapolMessageType.DATA, "FUNCTIONAL SHORT DATA"),
    U_DATA_DOWN_ACCEPT(0x43, TetrapolMessageType.DATA, "DATA DOWNLINK ACCEPT"),
    U_DATA_MSG_UP(0x44, TetrapolMessageType.DATA, "DATA MESSAGE UPLINK"),
    D_DATA_MSG_DOWN(0x45, TetrapolMessageType.DATA, "DATA MESSAGE DOWNLINK"),
    D_EXPLICIT_SHORT_DATA(0x46, TetrapolMessageType.DATA, "EXPLICIT SHORT DATA"),
    D_DATA_END(0x48, TetrapolMessageType.DATA, "DATA END"),
    D_DATAGRAM_NOTIFY(0x49, TetrapolMessageType.DATA, "DATAGRAM NOTIFY"),
    D_DATAGRAM(0x4A, TetrapolMessageType.DATA, "DATAGRAM"),
    D_BROADCAST(0x4B, TetrapolMessageType.DATA, "BROADCAST"),
    D_DATA_SERV(0x4C, TetrapolMessageType.DATA, "DATA SERVICE"),
    D_DATA_DOWN_STATUS(0x4E, TetrapolMessageType.DATA, "DATA DOWNLINK STATUS"),
    U_OCH_RELEASE(0x50, TetrapolMessageType.GROUP_CALL, "OPEN CHANNEL RELEASE"),
    U_OCH_SETUP(0x51, TetrapolMessageType.GROUP_CALL, "OPEN CHANNEL SETUP"),
    U_ECH_CLOSE(0x52, TetrapolMessageType.EMERGENCY, "EMERGENCY CHANNEL CLOSE"),
    D_EMERGENCY_NOTIFICATION(0x53, TetrapolMessageType.EMERGENCY, "EMERGENCY NOTIFICATION"),
    U_ECH_SETUP(0x54, TetrapolMessageType.EMERGENCY, "EMERGENCY CHANNEL SETUP"),
    D_GROUP_ACTIVATION(0x55, TetrapolMessageType.GROUP_CALL, "GROUP ACTIVATION"),
    D_ECH_ACTIVATION(0x56, TetrapolMessageType.EMERGENCY, "EMERGENCY CHANNEL ACTIVATION"),
    D_GROUP_END(0x57, TetrapolMessageType.GROUP_CALL, "GROUP END"),
    D_GROUP_IDLE(0x58, TetrapolMessageType.GROUP_CALL, "GROUP IDLE"),
    D_GROUP_REJECT(0x59, TetrapolMessageType.GROUP_CALL, "GROUP REJECT"),
    D_ECH_REJECT(0x5A, TetrapolMessageType.EMERGENCY, "EMERGENCY CHANNEL REJECT"),
    D_GROUP_PAGING(0x5B, TetrapolMessageType.GROUP_CALL, "GROUP PAGING"),
    D_BROADCAST_NOTIFICATION(0x5C, TetrapolMessageType.GROUP_CALL, "BROADCAST NOTIFICATION"),
    D_CRISIS_NOTIFICATION(0x5D, TetrapolMessageType.EMERGENCY, "CRISIS NOTIFICATION"),
    D_EMERGENCY_ACK(0x5F, TetrapolMessageType.EMERGENCY, "EMERGENCY ACK"),
    D_CONNECT_DCH(0x60, TetrapolMessageType.DATA, "CONNECT DATA CHANNEL"),
    D_CONNECT_CCH(0x62, TetrapolMessageType.CHANNEL_CONTROL, "CONNECT CONTROL CHANNEL"),
    D_DATA_AUTHENTICATION(0x63, TetrapolMessageType.SECURITY, "DATA AUTHENTICATION"),
    D_DATA_REQUEST(0x64, TetrapolMessageType.DATA, "DATA REQUEST"),
    D_DCH_OPEN(0x65, TetrapolMessageType.DATA, "DATA CHANNEL OPEN"),
    U_DATA_REQUEST(0x66, TetrapolMessageType.DATA, "DATA REQUEST"),
    D_EXTENDED_STATUS(0x67, TetrapolMessageType.DATA, "EXTENDED STATUS"),
    D_CCH_OPEN(0x68, TetrapolMessageType.CHANNEL_CONTROL, "CONTROL CHANNEL OPEN"),
    D_BROADCAST_WAITING(0x69, TetrapolMessageType.DATA, "BROADCAST WAITING"),
    D_ACCESS_DISABLED(0x70, TetrapolMessageType.SYSTEM, "ACCESS DISABLED"),
    D_TRAFFIC_ENABLED(0x71, TetrapolMessageType.SYSTEM, "TRAFFIC ENABLED"),
    D_TRAFFIC_DISABLED(0x72, TetrapolMessageType.SYSTEM, "TRAFFIC DISABLED"),
    U_DEVIATION_CLEAR(0x73, TetrapolMessageType.OTHER, "DEVIATION CLEAR"),
    U_DEVIATION_SET(0x74, TetrapolMessageType.OTHER, "DEVIATION SET"),
    D_DEVIATION_ON(0x76, TetrapolMessageType.OTHER, "DEVIATION ON"),
    D_ABILITY_MNGT(0x77, TetrapolMessageType.SYSTEM, "ABILITY MANAGEMENT"),
    D_SERVICE_DISABLED(0x78, TetrapolMessageType.SYSTEM, "SERVICE DISABLED"),
    D_EMERGENCY_NAK(0x80, TetrapolMessageType.EMERGENCY, "EMERGENCY NACK"),
    U_EMERGENCY_REQ(0x81, TetrapolMessageType.EMERGENCY, "EMERGENCY REQUEST"),
    D_GROUP_OVERLOAD_ID(0x82, TetrapolMessageType.GROUP_CALL, "GROUP OVERLOAD ID"),
    D_ECH_OVERLOAD_ID(0x83, TetrapolMessageType.EMERGENCY, "EMERGENCY CHANNEL OVERLOAD ID"),
    D_PRIORITY_GRP_WAITING(0x84, TetrapolMessageType.GROUP_CALL, "PRIORITY GROUP WAITING"),
    D_PRIORITY_GRP_ACTIVATION(0x85, TetrapolMessageType.GROUP_CALL, "PRIORITY GROUP ACTIVATION"),
    D_OC_ACTIVATION(0x86, TetrapolMessageType.GROUP_CALL, "OPEN CHANNEL ACTIVATION"),
    D_OC_REJECT(0x87, TetrapolMessageType.GROUP_CALL, "OPEN CHANNEL REJECT"),
    D_OC_PAGING(0x88, TetrapolMessageType.GROUP_CALL, "OPEN CHANNEL PAGING"),
    D_SYSTEM_INFO(0x90, TetrapolMessageType.SYSTEM, "SYSTEM INFORMATION"),
    D_GROUP_LIST(0x92, TetrapolMessageType.SYSTEM, "GROUP LIST"),
    D_GROUP_COMPOSITION(0x93, TetrapolMessageType.SYSTEM, "GROUP COMPOSITION"),
    D_NEIGHBOURING_CELL(0x94, TetrapolMessageType.SYSTEM, "NEIGHBOURING CELL"),
    D_ECCH_DESCRIPTION(0x95, TetrapolMessageType.SYSTEM, "EXTENDED CONTROL CHANNEL DESCRIPTION"),
    D_ADDITIONAL_PARTICIPANTS(0x96, TetrapolMessageType.GROUP_CALL, "ADDITIONAL PARTICIPANTS"),
    D_DDCH_DESCRIPTION(0x97, TetrapolMessageType.SYSTEM, "DEDICATED DATA CHANNEL DESCRIPTION"),
    D_TKG_PRIO_LIST(0x98, TetrapolMessageType.SYSTEM, "TALKGROUP PRIORITY LIST"),
    D_GROUP_MASTER(0x99, TetrapolMessageType.SYSTEM, "GROUP MASTER"),
    D_INFORMATION_DELIVERY(0xC5, TetrapolMessageType.DATA, "INFORMATION DELIVERY"),
    D_CALL_ACTIVATION(0xE0, TetrapolMessageType.INDIVIDUAL_CALL, "CALL ACTIVATION"),
    D_CALL_COMPOSITION(0xE1, TetrapolMessageType.INDIVIDUAL_CALL, "CALL COMPOSITION"),
    D_CALL_END(0xE2, TetrapolMessageType.INDIVIDUAL_CALL, "CALL END"),
    D_CALL_OVERLOAD_ID(0xE3, TetrapolMessageType.INDIVIDUAL_CALL, "CALL OVERLOAD ID"),
    UNKNOWN(-1, TetrapolMessageType.UNKNOWN, "UNKNOWN");

    private static final Map<Integer,TsduType> LOOKUP = new HashMap<>();

    static
    {
        for(TsduType type : values())
        {
            LOOKUP.putIfAbsent(type.getCodop(), type);
        }
    }

    private final int mCodop;
    private final TetrapolMessageType mMessageType;
    private final String mLabel;

    TsduType(int codop, TetrapolMessageType messageType, String label)
    {
        mCodop = codop;
        mMessageType = messageType;
        mLabel = label;
    }

    /**
     * Operation code value
     */
    public int getCodop()
    {
        return mCodop;
    }

    /**
     * Message category for the operation
     */
    public TetrapolMessageType getMessageType()
    {
        return mMessageType;
    }

    /**
     * Human readable label for the operation, without the downlink (D_) or uplink (U_) prefix.
     */
    public String getLabel()
    {
        return mLabel;
    }

    /**
     * Indicates if the TSDU is sent from the SwMI to the radio terminal (downlink).
     */
    public boolean isDownlink()
    {
        return name().startsWith("D_");
    }

    /**
     * Lookup the TSDU type from the operation code value.
     */
    public static TsduType fromCodop(int codop)
    {
        return LOOKUP.getOrDefault(codop, UNKNOWN);
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
