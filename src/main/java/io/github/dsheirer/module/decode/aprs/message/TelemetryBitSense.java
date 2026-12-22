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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;

/**
 * Active state of a station's digital telemetry channels and the project title (BITS.)
 */
public class TelemetryBitSense extends TelemetryDefinition
{
    //Least significant bit of each ASCII digit
    private static final FragmentedIntField SENSE = FragmentedIntField.of(7, 15, 23, 31, 39, 47, 55, 63);
    private static final int DIGITAL_CHANNEL_COUNT = 8;

    /**
     * Constructs an instance
     */
    public TelemetryBitSense(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.TELEMETRY_BIT_SENSE;
    }

    /**
     * Active states, where the most significant bit is digital channel 1
     */
    public int getSense()
    {
        return getInformation().getInt(SENSE, VALUES_START);
    }

    /**
     * Indicates if the digital channel is active when the bit value is one
     * @param channel 1 - 8
     */
    public boolean isActiveHigh(int channel)
    {
        return getInformation().get((channel - 1) * 8 + 7, VALUES_START);
    }

    /**
     * Project title
     */
    public String getTitle()
    {
        int start = VALUES_START + DIGITAL_CHANNEL_COUNT;
        return getInformation().getText(getInformation().is(start, ',') ? start + 1 : start);
    }

    @Override
    public String getDetails()
    {
        return "STATION:" + getAddressee() + " SENSE:" +
            getInformation().getText(VALUES_START, VALUES_START + DIGITAL_CHANNEL_COUNT) + " TITLE:" + getTitle();
    }
}
