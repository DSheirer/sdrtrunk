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
 * Call type of a group call.  The low four bits of a talkgroup address are status bits: bit 3 is the encryption
 * (SECURENET) flag and the low three bits are the call type.
 */
public enum CallType
{
    NORMAL(""),
    ANNOUNCEMENT("ANNOUNCEMENT"),
    EMERGENCY("EMERGENCY"),
    PATCH("PATCH"),
    EMERGENCY_PATCH("EMERGENCY PATCH"),
    EMERGENCY_MULTISELECT("EMERGENCY MULTISELECT"),
    UNDEFINED("UNDEFINED"),
    MULTISELECT("MULTISELECT");

    /**
     * Status bits of a talkgroup address
     */
    public static final int STATUS_MASK = 0xF;
    private static final int ENCRYPTED_FLAG = 0x8;
    private static final int CALL_TYPE_MASK = 0x7;
    private final String mLabel;

    CallType(String label)
    {
        mLabel = label;
    }

    /**
     * Call type from the status bits of a talkgroup address.
     * @param address of the talkgroup with status bits
     * @return call type
     */
    public static CallType fromAddress(int address)
    {
        return values()[address & CALL_TYPE_MASK];
    }

    /**
     * Indicates if the status bits of the talkgroup address flag an encrypted (SECURENET) call.
     * @param address of the talkgroup with status bits
     */
    public static boolean isEncrypted(int address)
    {
        return (address & ENCRYPTED_FLAG) != 0;
    }

    /**
     * Talkgroup with the status bits cleared, so that a call has the same talkgroup whatever its call type.  This is
     * the value that talkgroup listings use.
     * @param address of the talkgroup with status bits
     * @return talkgroup
     */
    public static int getTalkgroup(int address)
    {
        return address & ~STATUS_MASK;
    }

    /**
     * Describes the status bits of a talkgroup address, for example EMERGENCY or ENCRYPTED PATCH.
     * @param address of the talkgroup with status bits
     * @return description, or an empty string for a normal clear call.
     */
    public static String getCallOptions(int address)
    {
        String label = fromAddress(address).toString();

        if(isEncrypted(address))
        {
            return label.isEmpty() ? "ENCRYPTED" : "ENCRYPTED " + label;
        }

        return label;
    }

    /**
     * Indicates if this is a patch call type
     */
    public boolean isPatch()
    {
        return this == PATCH || this == EMERGENCY_PATCH;
    }

    /**
     * Indicates if this is a multiselect call type
     */
    public boolean isMultiselect()
    {
        return this == MULTISELECT || this == EMERGENCY_MULTISELECT;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
