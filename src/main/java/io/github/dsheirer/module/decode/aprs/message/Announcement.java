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
 * Announcement to all stations: the addressee is BLN and an announcement identifier of A to Z.
 */
public class Announcement extends AddressedMessage
{
    private static final IntField IDENTIFIER = IntField.length8(32);

    /**
     * Constructs an instance
     */
    public Announcement(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.ANNOUNCEMENT;
    }

    /**
     * Announcement identifier, A to Z
     */
    public char getAnnouncementIdentifier()
    {
        return (char)getInformation().getInt(IDENTIFIER, 0);
    }
}
