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

/**
 * Query that is addressed to one station, for example ?APRSD for the stations that it received directly.
 */
public class DirectedQuery extends AddressedMessage
{
    private static final int QUERY_START = TEXT_START + 1;

    /**
     * Constructs an instance
     */
    public DirectedQuery(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.DIRECTED_QUERY;
    }

    /**
     * Query, optionally followed by a callsign
     */
    public String getQuery()
    {
        return getInformation().getText(QUERY_START);
    }

    /**
     * Description of the query
     */
    public String getDescription()
    {
        String type = getQuery().split("[ ?]", 2)[0];

        return switch(type.toUpperCase())
        {
            case "APRSD" -> "STATIONS HEARD DIRECT";
            case "APRSH" -> "STATION HEARD";
            case "APRSM" -> "OUTSTANDING MESSAGES";
            case "APRSO" -> "OBJECTS";
            case "APRSP" -> "POSITION";
            case "APRSS" -> "STATUS";
            case "APRST", "PING" -> "TRACE ROUTE";
            default -> type;
        };
    }

    @Override
    public String getDetails()
    {
        return "TO:" + getAddressee() + " " + getDescription() + " [" + getQuery() + "]";
    }
}
