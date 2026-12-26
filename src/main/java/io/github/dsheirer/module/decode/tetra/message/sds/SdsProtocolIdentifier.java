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

package io.github.dsheirer.module.decode.tetra.message.sds;

/**
 * SDS type 4 protocol identifier values (EN 300 392-2 table 29.21).  Values of 128 and greater use the SDS-TL
 * transport layer.
 */
public enum SdsProtocolIdentifier
{
    OTAK(0x01, "OTAK"),
    SIMPLE_TEXT_MESSAGING(0x02, "SIMPLE TEXT"),
    SIMPLE_LOCATION(0x03, "SIMPLE LOCATION"),
    WIRELESS_DATAGRAM_PROTOCOL(0x04, "WAP WDP"),
    WIRELESS_CONTROL_MESSAGE_PROTOCOL(0x05, "WAP WCMP"),
    MANAGED_DMO(0x06, "MANAGED DMO"),
    PIN_AUTHENTICATION(0x07, "PIN AUTHENTICATION"),
    END_TO_END_ENCRYPTED(0x08, "END-TO-END ENCRYPTED"),
    SIMPLE_IMMEDIATE_TEXT_MESSAGING(0x09, "SIMPLE IMMEDIATE TEXT"),
    LOCATION_INFORMATION_PROTOCOL(0x0A, "LOCATION INFORMATION PROTOCOL"),
    NET_ASSIST_PROTOCOL(0x0B, "NET ASSIST"),
    CONCATENATED_SDS(0x0C, "CONCATENATED"),
    SIMPLE_AGNSS(0x0E, "SIMPLE AGNSS"),
    TEXT_MESSAGING(0x82, "TEXT"),
    LOCATION_SYSTEM(0x83, "LOCATION"),
    TL_WIRELESS_DATAGRAM_PROTOCOL(0x84, "WAP WDP"),
    TL_WIRELESS_CONTROL_MESSAGE_PROTOCOL(0x85, "WAP WCMP"),
    TL_MANAGED_DMO(0x86, "MANAGED DMO"),
    TL_END_TO_END_ENCRYPTED(0x88, "END-TO-END ENCRYPTED"),
    IMMEDIATE_TEXT_MESSAGING(0x89, "IMMEDIATE TEXT"),
    USER_DATA_HEADER(0x8A, "USER DATA HEADER"),
    TL_CONCATENATED_SDS(0x8C, "CONCATENATED"),
    AGNSS(0x8D, "AGNSS"),
    UNKNOWN(-1, "UNKNOWN PROTOCOL");

    private final int mValue;
    private final String mLabel;

    SdsProtocolIdentifier(int value, String label)
    {
        mValue = value;
        mLabel = label;
    }

    public int getValue()
    {
        return mValue;
    }

    public static SdsProtocolIdentifier fromValue(int value)
    {
        for(SdsProtocolIdentifier identifier: values())
        {
            if(identifier.mValue == value)
            {
                return identifier;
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
