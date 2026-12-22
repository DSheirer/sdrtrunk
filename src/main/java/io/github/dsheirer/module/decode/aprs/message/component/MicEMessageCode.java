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

package io.github.dsheirer.module.decode.aprs.message.component;

/**
 * Mic-E message code: the status that the operator selected.
 */
public enum MicEMessageCode
{
    OFF_DUTY("Off Duty"),
    EN_ROUTE("En Route"),
    IN_SERVICE("In Service"),
    RETURNING("Returning"),
    COMMITTED("Committed"),
    SPECIAL("Special"),
    PRIORITY("Priority"),
    CUSTOM_0("Custom 0"),
    CUSTOM_1("Custom 1"),
    CUSTOM_2("Custom 2"),
    CUSTOM_3("Custom 3"),
    CUSTOM_4("Custom 4"),
    CUSTOM_5("Custom 5"),
    CUSTOM_6("Custom 6"),
    EMERGENCY("EMERGENCY"),
    UNKNOWN("Unknown");

    private final String mLabel;

    MicEMessageCode(String label)
    {
        mLabel = label;
    }

    /**
     * Message code for the bits
     * @param code bits A, B and C, where all of the bits set is code 0
     * @param standard the code bits that were sent with the standard characters.  The set bits must all be standard or
     * all be custom.
     */
    public static MicEMessageCode fromValue(int code, int standard)
    {
        if(code == 0)
        {
            return EMERGENCY;
        }
        else if(standard == code)
        {
            return values()[7 - code];
        }

        return standard == 0 ? values()[CUSTOM_0.ordinal() + 7 - code] : UNKNOWN;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
