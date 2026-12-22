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
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Station capabilities: comma separated tokens, or tokens with a value.  For example: &lt;IGATE,MSG_CNT=43,LOC_CNT=14
 */
public class StationCapabilities extends APRSMessage
{
    /**
     * Constructs an instance
     */
    public StationCapabilities(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.STATION_CAPABILITIES;
    }

    /**
     * Capabilities, where the value is an empty string for a token without a value.
     */
    public Map<String,String> getCapabilities()
    {
        Map<String,String> capabilities = new LinkedHashMap<>();

        for(String capability : getInformation().getText(CONTENT_START).split(","))
        {
            String[] parts = capability.split("=", 2);

            if(!parts[0].isBlank())
            {
                capabilities.put(parts[0].trim(), parts.length == 2 ? parts[1].trim() : "");
            }
        }

        return Collections.unmodifiableMap(capabilities);
    }

    @Override
    public String getDetails()
    {
        return getInformation().getText(CONTENT_START);
    }
}
