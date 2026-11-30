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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * RejectCause information element values
 */
public enum RejectCause
{
    ITSI_ATSI_UNKNOWN(1, "ITSI/ATSI UNKNOWN"),
    ILLEGAL_MS(2, "ILLEGAL MS"),
    LA_NOT_ALLOWED(3, "LA NOT ALLOWED"),
    LA_UNKNOWN(4, "LA UNKNOWN"),
    NETWORK_FAILURE(5, "NETWORK FAILURE"),
    CONGESTION(6, "CONGESTION"),
    FORWARD_REGISTRATION_FAILURE(7, "FORWARD REGISTRATION FAILURE"),
    SERVICE_NOT_SUBSCRIBED(8, "SERVICE NOT SUBSCRIBED"),
    MANDATORY_ELEMENT_ERROR(9, "MANDATORY ELEMENT ERROR"),
    MESSAGE_CONSISTENCY_ERROR(10, "MESSAGE CONSISTENCY ERROR"),
    ROAMING_NOT_SUPPORTED(11, "ROAMING NOT SUPPORTED"),
    MIGRATION_NOT_SUPPORTED(12, "MIGRATION NOT SUPPORTED"),
    NO_CIPHER_KSG(13, "NO CIPHER KSG"),
    CIPHER_KSG_NOT_SUPPORTED(14, "CIPHER KSG NOT SUPPORTED"),
    CIPHER_KEY_TYPE_NOT_AVAILABLE(15, "CIPHER KEY TYPE NOT AVAILABLE"),
    CIPHER_KEY_NOT_AVAILABLE(16, "CIPHER KEY NOT AVAILABLE"),
    CIPHERING_REQUIRED(18, "CIPHERING REQUIRED"),
    AUTHENTICATION_FAILURE(19, "AUTHENTICATION FAILURE"),
    CA_CELL_NOT_PERMITTED(20, "CA CELL NOT PERMITTED"),
    DA_CELL_NOT_PERMITTED(21, "DA CELL NOT PERMITTED"),
    RESERVED(-1, "RESERVED");

    private final int mValue;
    private final String mLabel;

    RejectCause(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    public int getValue()
    {
        return mValue;
    }

    /**
     * Entry for the transmitted value
     */
    public static RejectCause fromValue(int value)
    {
        for(RejectCause entry: values())
        {
            if(entry.mValue == value)
            {
                return entry;
            }
        }

        return RESERVED;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
