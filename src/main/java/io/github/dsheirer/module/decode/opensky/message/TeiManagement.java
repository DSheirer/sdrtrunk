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

/**
 * Additional TEI management messages: request, check and check response.
 * Keep these messages informational until confirmed with recordings.
 */
public final class TeiManagement extends LinkMessage
{
    private final Opcode mOpcode;

    private TeiManagement(CorrectedBinaryMessage message, Opcode opcode)
    {
        super(message);
        mOpcode = opcode;
    }

    static TeiManagement create(CorrectedBinaryMessage message, Opcode opcode)
    {
        //Request and response contain a six-octet equipment ID. Request adds at least 12 octets.
        int start = opcode == Opcode.TEI_CHECK ? 2 : 8;
        int length = getTeiLength(message, start);
        boolean valid = opcode == Opcode.TEI_REQUEST ? getOctets(message) >= 20 :
            length > 0 && getOctets(message) == start + length;
        return valid ? new TeiManagement(message, opcode) : null;
    }

    public Opcode getOpcode()
    {
        return mOpcode;
    }

    @Override
    public String toString()
    {
        return switch(mOpcode)
        {
            case TEI_REQUEST -> "TEI REQUEST (0F01)";
            case TEI_CHECK -> "TEI CHECK (0F04) TEI:" + getTei(getMessage(), 2);
            case TEI_CHECK_RESPONSE -> "TEI CHECK RESPONSE (0F05) TEI:" + getTei(getMessage(), 8);
            default -> throw new IllegalStateException();
        };
    }
}
