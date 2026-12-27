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
 * Removes a unit's temporary equipment identifier (TEI).  Sent after the unit doesn't answer several DISC frames.
 */
public class TeiRemoval extends OpenSkyLinkMessage
{
    static final int OPCODE = 0x0F06;
    private static final int TEI_OCTET = 2;

    TeiRemoval(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int length = getTeiLength(message, TEI_OCTET);
        return length > 0 && getOctets(message) == TEI_OCTET + length;
    }

    public int getTei()
    {
        return getTei(getMessage(), TEI_OCTET);
    }

    @Override
    public String toString()
    {
        return "REMOVE TEI:" + getTei();
    }
}
