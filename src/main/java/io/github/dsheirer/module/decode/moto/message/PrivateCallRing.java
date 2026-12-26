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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Private call ring, or the acknowledgement of one.  Two words: the called radio, with command 0x308 for an analog
 * call or 0x321 for a digital call, then the calling radio with command 0x315 for an encrypted call, 0x317 for a clear
 * call or 0x318 for the acknowledgement.
 */
public class PrivateCallRing extends UnitToUnitMessage
{
    /**
     * Commands of the second word
     */
    public static final int COMMAND_ENCRYPTED = 0x315;
    public static final int COMMAND_CLEAR = 0x317;
    public static final int COMMAND_ACKNOWLEDGE = 0x318;
    private static final int COMMAND_DIGITAL = 0x321;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the called radio
     * @param second word, with the calling radio
     */
    public PrivateCallRing(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.PRIVATE_CALL_RING;
    }

    /**
     * Indicates if the ring is for a digital call.
     */
    public boolean isDigital()
    {
        return getWord(0).getCommand() == COMMAND_DIGITAL;
    }

    /**
     * Indicates if the ring is for an encrypted call.
     */
    public boolean isEncrypted()
    {
        return getWord(1).getCommand() == COMMAND_ENCRYPTED;
    }

    /**
     * Indicates if this message acknowledges a ring.
     */
    public boolean isAcknowledge()
    {
        return getWord(1).getCommand() == COMMAND_ACKNOWLEDGE;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder(super.toString());

        if(isAcknowledge())
        {
            sb.append(" ACKNOWLEDGE");
        }
        else
        {
            sb.append(isDigital() ? " DIGITAL" : " ANALOG").append(isEncrypted() ? " ENCRYPTED" : "");
        }

        return sb.toString();
    }
}
