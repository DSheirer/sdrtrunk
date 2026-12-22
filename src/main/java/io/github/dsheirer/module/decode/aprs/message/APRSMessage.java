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
 * APRS message base class: an AX.25 unnumbered information frame, where the first octet of the information field is the
 * APRS data type identifier.
 */
public abstract class APRSMessage extends AX25Message
{
    /**
     * Octet that follows the data type identifier
     */
    protected static final int CONTENT_START = 1;

    /**
     * Constructs an instance
     * @param message with the frame content, including the frame check sequence (FCS)
     * @param valid true if the frame passed the FCS
     * @param timestamp when the frame was received
     */
    protected APRSMessage(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    /**
     * APRS data type identifier
     */
    public char getDataTypeIdentifier()
    {
        return (char)getInformation().getOctet(0);
    }

    @Override
    public abstract APRSMessageType getMessageType();

    @Override
    public abstract String getDetails();

    /**
     * The destination address of an APRS message identifies the software or device, or has content, so only an
     * addressed message type has a TO station.
     */
    @Override
    protected String getAddressedTo()
    {
        return null;
    }
}
