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
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;

/**
 * Base class for the messages that define the content of a station's telemetry reports.  The addressee is the station
 * that sends the telemetry.  Definitions are in channel order: analog 1 - 5 and then digital 1 - 8, where the trailing
 * channels can be omitted.
 */
public abstract class TelemetryDefinition extends AddressedMessage
{
    static final int VALUES_START = TEXT_START + 5;
    static final int ANALOG_CHANNEL_COUNT = 5;

    /**
     * Constructs an instance
     */
    protected TelemetryDefinition(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    /**
     * Comma separated values
     */
    protected List<String> getValues()
    {
        return List.of(getInformation().getText(VALUES_START).split(",", -1));
    }

    /**
     * Definitions of the analog channels
     */
    public List<String> getAnalog()
    {
        List<String> values = getValues();
        return values.subList(0, Math.min(ANALOG_CHANNEL_COUNT, values.size()));
    }

    /**
     * Definitions of the digital channels
     */
    public List<String> getDigital()
    {
        List<String> values = getValues();
        return values.size() > ANALOG_CHANNEL_COUNT ? values.subList(ANALOG_CHANNEL_COUNT, values.size()) :
            Collections.emptyList();
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");
        joiner.add("STATION:" + getAddressee());
        append(joiner, "A", getAnalog());
        append(joiner, "D", getDigital());
        return joiner.toString();
    }

    private static void append(StringJoiner joiner, String prefix, List<String> values)
    {
        for(int x = 0; x < values.size(); x++)
        {
            if(!values.get(x).isBlank())
            {
                joiner.add(prefix + (x + 1) + ":" + values.get(x).trim());
            }
        }
    }
}
