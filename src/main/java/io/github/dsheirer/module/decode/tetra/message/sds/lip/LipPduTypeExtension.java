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


package io.github.dsheirer.module.decode.tetra.message.sds.lip;

/**
 * Location information protocol PDU type extension (ETSI TS 100 392-18-1 clause 6.3.62)
 */
public enum LipPduTypeExtension
{
    RESERVED_0(0, "RESERVED", false),
    IMMEDIATE_LOCATION_REPORT(1, "IMMEDIATE LOCATION REPORT", true),
    RESERVED_2(2, "RESERVED", false),
    LONG_LOCATION_REPORT(3, "LONG LOCATION REPORT", false),
    LOCATION_REPORT_ACKNOWLEDGEMENT(4, "LOCATION REPORT ACKNOWLEDGEMENT", false),
    BASIC_LOCATION_PARAMETERS(5, "BASIC LOCATION PARAMETERS", true),
    ADD_MODIFY_TRIGGER(6, "ADD/MODIFY TRIGGER", true),
    REMOVE_TRIGGER(7, "REMOVE TRIGGER", true),
    REPORT_TRIGGER(8, "REPORT TRIGGER", true),
    REPORT_BASIC_LOCATION_PARAMETERS(9, "REPORT BASIC LOCATION PARAMETERS", true),
    LOCATION_REPORTING_ENABLE_DISABLE(10, "LOCATION REPORTING ENABLE/DISABLE", true),
    LOCATION_REPORTING_TEMPORARY_CONTROL(11, "LOCATION REPORTING TEMPORARY CONTROL", true),
    BACKLOG(12, "BACKLOG", false),
    RESERVED_13(13, "RESERVED", false),
    RESERVED_14(14, "RESERVED", false),
    RESERVED_15(15, "RESERVED", false);

    private final int mValue;
    private final String mLabel;
    private final boolean mRequestResponse;

    LipPduTypeExtension(int value, String label, boolean requestResponse)
    {
        mValue = value;
        mLabel = label;
        mRequestResponse = requestResponse;
    }

    public int getValue()
    {
        return mValue;
    }

    /**
     * Indicates if the PDU type extension is followed by the request/response information element
     */
    public boolean hasRequestResponse()
    {
        return mRequestResponse;
    }

    public static LipPduTypeExtension fromValue(int value)
    {
        return values()[value & 15];
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
