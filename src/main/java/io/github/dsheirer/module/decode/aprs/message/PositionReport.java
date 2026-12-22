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
 * Position report without a timestamp, for a station with (=) or without (!) APRS messaging.
 */
public class PositionReport extends LocationReport
{
    /**
     * Constructs an instance
     * @param message with the frame content
     * @param valid true if the frame passed the FCS
     * @param timestamp when the frame was received
     * @param identifierOctet with the data type identifier, which some devices precede with other text
     */
    public PositionReport(BinaryMessage message, boolean valid, long timestamp, int identifierOctet)
    {
        super(message, valid, timestamp);
        parsePosition(identifierOctet + 1);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.POSITION;
    }

    /**
     * Indicates if the station is capable of APRS messaging
     */
    public boolean isMessagingCapable()
    {
        return getDataTypeIdentifier() == '=';
    }
}
