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
import io.github.dsheirer.bits.IntField;

/**
 * User defined data: a user identifier, a user defined packet type and content in the user's own format.  The identifier
 * { is for experiments.
 */
public class UserDefined extends APRSMessage
{
    private static final IntField USER_IDENTIFIER = IntField.length8(8);
    private static final IntField PACKET_TYPE = IntField.length8(16);
    private static final int DATA_START = 3;

    /**
     * Constructs an instance
     */
    public UserDefined(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.USER_DEFINED;
    }

    /**
     * User identifier
     */
    public String getUserIdentifier()
    {
        return getInformation().contains(USER_IDENTIFIER, 0) ?
            String.valueOf((char)getInformation().getInt(USER_IDENTIFIER, 0)) : "";
    }

    /**
     * Packet type
     */
    public String getPacketType()
    {
        return getInformation().contains(PACKET_TYPE, 0) ?
            String.valueOf((char)getInformation().getInt(PACKET_TYPE, 0)) : "";
    }

    /**
     * Indicates if this is an experimental format
     */
    public boolean isExperimental()
    {
        return getUserIdentifier().equals("{");
    }

    /**
     * Content
     */
    public String getData()
    {
        return getInformation().getText(DATA_START);
    }

    @Override
    public String getDetails()
    {
        return (isExperimental() ? "EXPERIMENTAL" : "USER:" + getInformation().getText(1, 2)) + " TYPE:" +
            getInformation().getText(2, 3) + " " + getData();
    }
}
