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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Creates the messages in data link frames
 */
public final class OpenSkyLinkMessageFactory
{
    private static final IntField DISCRIMINATOR = IntField.length8(0);
    private static final IntField BROADCAST_OPCODE = IntField.length8(8);
    private static final IntField OPCODE = IntField.length16(0);

    private OpenSkyLinkMessageFactory()
    {
    }

    /**
     * Creates the message
     * @param information field of the frame, with at least one octet
     * @param broadcast true for an unnumbered (UI) frame that is addressed to all units, false for a frame to one unit
     * @return message, which is an UnknownLinkMessage if the type isn't recognized or the length is wrong for the type
     */
    public static OpenSkyLinkMessage create(byte[] information, boolean broadcast)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.from(information));

        if(information.length < 2)
        {
            return new UnknownLinkMessage(message);
        }

        OpenSkyLinkMessage created = broadcast ? createBroadcast(message) : createUnit(message);
        return created != null ? created : new UnknownLinkMessage(message);
    }

    private static OpenSkyLinkMessage createBroadcast(CorrectedBinaryMessage message)
    {
        if(message.getInt(DISCRIMINATOR) == OpenSkyBroadcast.DISCRIMINATOR)
        {
            return switch(message.getInt(BROADCAST_OPCODE))
            {
                case SiteBroadcast.OPCODE -> SiteInformation.isValid(message) ? new SiteBroadcast(message) : null;
                case NeighborBroadcast.OPCODE -> SiteInformation.isValid(message) ? new NeighborBroadcast(message) : null;
                case NeighborListBroadcast.OPCODE ->
                    NeighborListBroadcast.isValid(message) ? new NeighborListBroadcast(message) : null;
                case CallsignBroadcast.OPCODE -> CallsignBroadcast.isValid(message) ? new CallsignBroadcast(message) : null;
                case PeriodicBroadcast.OPCODE -> PeriodicBroadcast.isValid(message) ? new PeriodicBroadcast(message) : null;
                default -> null;
            };
        }

        return switch(message.getInt(OPCODE))
        {
            case TeiAssignment.OPCODE -> TeiAssignment.isValid(message) ? new TeiAssignment(message) : null;
            case TeiRemoval.OPCODE -> TeiRemoval.isValid(message) ? new TeiRemoval(message) : null;
            default -> null;
        };
    }

    private static OpenSkyLinkMessage createUnit(CorrectedBinaryMessage message)
    {
        return switch(message.getInt(OPCODE))
        {
            case RegistrationAccept.OPCODE -> RegistrationAccept.isValid(message) ? new RegistrationAccept(message) : null;
            case ServiceMessage.OPCODE -> ServiceMessage.isValid(message) ? new ServiceMessage(message) : null;
            default -> SecurityMessage.isValid(message) ? new SecurityMessage(message) : null;
        };
    }
}
