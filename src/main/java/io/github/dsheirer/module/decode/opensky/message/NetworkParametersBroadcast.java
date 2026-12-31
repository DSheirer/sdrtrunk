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
 * Parameters for the radios, in one of two broadcasts that are sent together.  On Centerpoint Energy, some of the sites
 * send them every 256 seconds, always with the same content.  Some of the values are probably signal levels that radios use
 * to change sites, but that's inferred, and the other fields are unknown, so the content is shown in hexadecimal.
 */
public class NetworkParametersBroadcast extends Broadcast
{
    private static final int CONTENT_OCTET = 2;

    NetworkParametersBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) > CONTENT_OCTET;
    }

    /** Number of the broadcast, 1 or 2 */
    public int getNumber()
    {
        return getOpcode() == Opcode.NETWORK_PARAMETERS_1_BROADCAST ? 1 : 2;
    }

    @Override
    public String toString()
    {
        return "NETWORK PARAMETERS " + getNumber() + " MSG:" + getMessage().toHexString();
    }
}
