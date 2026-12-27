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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Message to a registered unit.  Only the sign off is understood: the network then disconnects the unit's data link.
 */
public class ServiceMessage extends OpenSkyLinkMessage
{
    static final int OPCODE = 0x000B;
    static final int TAG_REGISTRATION = 0x67;
    static final int TAG_SERVICE = 0x68;
    /** Follows a registration accept */
    public static final int TYPE_REGISTERED = 0x9A;
    public static final int TYPE_SIGN_OFF = 0x9C;
    private static final int HEADER_OCTETS = 5;
    private static final IntField TAG = IntField.length8(16);
    private static final IntField LENGTH = IntField.length16(24);
    private static final IntField TYPE = IntField.length8(56);

    ServiceMessage(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return message.size() > TYPE.end() && message.getInt(TAG) == TAG_SERVICE &&
            getOctets(message) == HEADER_OCTETS + message.getInt(LENGTH);
    }

    public int getType()
    {
        return getMessage().getInt(TYPE);
    }

    /**
     * Indicates that the network is ending the unit's registration
     */
    public boolean isSignOff()
    {
        return getType() == TYPE_SIGN_OFF;
    }

    @Override
    public String toString()
    {
        return isSignOff() ? "SIGN OFF" : String.format("SERVICE MESSAGE TYPE:%02X", getType());
    }
}
