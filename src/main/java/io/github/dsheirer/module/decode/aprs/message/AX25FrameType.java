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
 * AX.25 version 2.2 frame types
 */
public enum AX25FrameType
{
    INFORMATION("I", 0),
    RECEIVE_READY("RR", 0),
    RECEIVE_NOT_READY("RNR", 1),
    REJECT("REJ", 2),
    SELECTIVE_REJECT("SREJ", 3),
    SET_ASYNCHRONOUS_BALANCED_MODE_EXTENDED("SABME", 0x0F),
    SET_ASYNCHRONOUS_BALANCED_MODE("SABM", 0x07),
    DISCONNECT("DISC", 0x08),
    DISCONNECTED_MODE("DM", 0x03),
    UNNUMBERED_ACKNOWLEDGE("UA", 0x0C),
    FRAME_REJECT("FRMR", 0x11),
    UNNUMBERED_INFORMATION("UI", 0x00),
    EXCHANGE_IDENTIFICATION("XID", 0x17),
    TEST("TEST", 0x1C),
    UNKNOWN("UNKNOWN", -1);

    private final String mLabel;
    private final int mValue;

    AX25FrameType(String label, int value)
    {
        mLabel = label;
        mValue = value;
    }

    /**
     * Supervisory frame type from the two supervisory function bits
     */
    public static AX25FrameType fromSupervisory(int value)
    {
        return switch(value)
        {
            case 0 -> RECEIVE_READY;
            case 1 -> RECEIVE_NOT_READY;
            case 2 -> REJECT;
            case 3 -> SELECTIVE_REJECT;
            default -> UNKNOWN;
        };
    }

    /**
     * Unnumbered frame type from the five modifier bits
     */
    public static AX25FrameType fromUnnumbered(int value)
    {
        for(AX25FrameType type : values())
        {
            if(type.ordinal() >= SET_ASYNCHRONOUS_BALANCED_MODE_EXTENDED.ordinal() && type.mValue == value)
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
