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
 * Bulletin to a group of stations: the addressee is BLN, a bulletin number and a group name of up to five characters.
 */
public class GroupBulletin extends AddressedMessage
{
    private static final IntField IDENTIFIER = IntField.length8(32);
    private static final int GROUP_START = 5;
    private static final int GROUP_END = 10;

    /**
     * Constructs an instance
     */
    public GroupBulletin(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.GROUP_BULLETIN;
    }

    /**
     * Bulletin number, 0 to 9
     */
    public char getBulletinNumber()
    {
        return (char)getInformation().getInt(IDENTIFIER, 0);
    }

    /**
     * Group name
     */
    public String getGroup()
    {
        return getInformation().getText(GROUP_START, GROUP_END);
    }
}
