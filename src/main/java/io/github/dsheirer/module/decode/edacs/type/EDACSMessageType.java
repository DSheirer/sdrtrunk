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

package io.github.dsheirer.module.decode.edacs.type;

/**
 * EDACS message types.
 *
 * The values are for Extended Addressing.  Its control channel messages are identified by a 5-bit message type (MT1).  An MT1 value of 0x1F is
 * followed by a 4-bit second message type (MT2).  See US patent 7,546,135 B2, figure 2b.
 */
public enum EDACSMessageType
{
    TDMA_GROUP_CALL("TDMA Group Call", 0x01),
    DATA_GROUP_CALL("Data Group Call", 0x02),
    DIGITAL_GROUP_CALL("Digital Group Call", 0x03),
    ANALOG_GROUP_CALL("Analog Group Call", 0x06),
    INDIVIDUAL_CALL("Individual Call", 0x10),
    CHANNEL_ASSIGNMENT("Channel Assignment", 0x12),
    ALL_CALL("All Call", 0x16),
    LOGIN("Login", 0x19),
    INITIATE_TEST_CALL("Initiate Test Call", 0x1F, 0x0),
    ADJACENT_SITE("Adjacent Site", 0x1F, 0x1),
    STATUS_MESSAGE("Status/Message", 0x1F, 0x4),
    UNIT_ENABLE_DISABLE("Unit Enable/Disable", 0x1F, 0x7),
    SYSTEM_INFORMATION("System Information", 0x1F, 0x8),
    SITE_ID("Site ID", 0x1F, 0xA),
    DYNAMIC_REGROUP_PLAN("Dynamic Regroup Plan", 0x1F, 0xB),
    DYNAMIC_REGROUP_DETAIL("Dynamic Regroup Detail", 0x1F, 0xC),
    UNKNOWN("Unknown", -1),

    //Standard and Networked only.  Their other messages use the types above, but not the MT1 and MT2 values.
    DATA_CALL("Data Call", -1),
    INTERCONNECT_CALL("Interconnect Call", -1),
    SYSTEM_ASSIGNED_ID("System Assigned ID", -1),
    CONSOLE_UNKEY_DROP("Console Unkey/Drop", -1),
    CANCEL_DYNAMIC_REGROUP("Cancel Dynamic Regroup", -1),
    EXTENDED_SITE_OPTIONS("Extended Site Options", -1),
    AUXILIARY_CONTROL_CHANNEL("Auxiliary Control Channel", -1),

    PROVOICE_VOICE("ProVoice Voice", -1),
    PROVOICE_SIGNALLING("ProVoice Signalling", -1),
    PROVOICE_END_OF_TRANSMISSION("ProVoice End Of Transmission", -1);

    /**
     * MT1 value that indicates the message type is in the MT2 field.
     */
    public static final int MT1_EXTENDED = 0x1F;
    private static final int NO_MT2 = -1;

    private final String mLabel;
    private final int mMT1;
    private final int mMT2;

    /**
     * Constructs an instance
     * @param label for the type
     * @param mt1 message type 1 value, or -1 for a type that is not a control channel message type
     */
    EDACSMessageType(String label, int mt1)
    {
        this(label, mt1, NO_MT2);
    }

    /**
     * Constructs an instance
     * @param label for the type
     * @param mt1 message type 1 value
     * @param mt2 message type 2 value
     */
    EDACSMessageType(String label, int mt1, int mt2)
    {
        mLabel = label;
        mMT1 = mt1;
        mMT2 = mt2;
    }

    /**
     * Looks up the Extended Addressing control channel message type.
     * @param mt1 message type 1 value
     * @param mt2 message type 2 value, which is only used when MT1 is 0x1F
     * @return message type or UNKNOWN
     */
    public static EDACSMessageType fromValue(int mt1, int mt2)
    {
        for(EDACSMessageType type : values())
        {
            if(type.mMT1 == mt1 && (mt1 != MT1_EXTENDED || type.mMT2 == mt2))
            {
                return type;
            }
        }

        return UNKNOWN;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
