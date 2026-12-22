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

package io.github.dsheirer.module.decode.tetrapol.message.link;

/**
 * HDLC command field values (PAS 0001-3-3 7.4).  The command octet is in field order (bit 8 is the most significant).
 */
public enum HdlcCommand
{
    INFORMATION(0x00, 0x01, "I"),
    RECEIVE_READY(0x01, 0x0F, "RR"),
    RECEIVE_NOT_READY(0x05, 0x0F, "RNR"),
    REJECT(0x09, 0x0F, "REJ"),
    DATA_ACKNOWLEDGE_CHANNEL(0x0D, 0x0F, "DACH"),
    UNNUMBERED_INFORMATION(0x03, 0xEF, "UI"),
    DISCONNECT(0x43, 0xEF, "DISC"),
    UNNUMBERED_ACKNOWLEDGE(0x63, 0xEF, "UA"),
    SET_NORMAL_RESPONSE_MODE(0x83, 0xEF, "SNRM"),
    UI_CIRCUIT_DATA(0xA3, 0xFF, "UI_CD"),
    UI_VOICE_CHANNEL(0xC3, 0xFF, "UI_VCH"),
    UI_P0(0x07, 0xEF, "UI_P0"),
    UNNUMBERED_RECEIVE_READY(0x27, 0x2F, "U_RR"),
    FRAME_REJECT(0x87, 0xEF, "FRMR"),
    DISCONNECTED_MODE(0x0F, 0xEF, "DM"),
    UNKNOWN(-1, 0, "UNKNOWN");

    private final int mValue;
    private final int mMask;
    private final String mLabel;

    HdlcCommand(int value, int mask, String label)
    {
        mValue = value;
        mMask = mask;
        mLabel = label;
    }

    /**
     * Identifies the command from the command octet value.
     */
    public static HdlcCommand fromValue(int value)
    {
        for(HdlcCommand command : values())
        {
            if(command != UNKNOWN && (value & command.mMask) == command.mValue)
            {
                return command;
            }
        }

        return UNKNOWN;
    }

    /**
     * Indicates if this is an unnumbered information command that carries a transport layer datagram.
     */
    public boolean isUnnumberedInformation()
    {
        return this == UNNUMBERED_INFORMATION;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
