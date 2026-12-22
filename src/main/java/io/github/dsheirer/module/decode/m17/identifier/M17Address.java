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

package io.github.dsheirer.module.decode.m17.identifier;

/**
 * M17 48-bit address encoding.  A callsign of up to 9 characters is encoded in base 40, with the first character in the
 * least significant digit.
 */
public class M17Address
{
    public static final String BROADCAST = "@ALL";
    private static final String ALPHABET = " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-/.";
    private static final int BASE = ALPHABET.length();
    private static final long BROADCAST_VALUE = 0xFFFFFFFFFFFFL;
    //40^9: first address after the callsigns
    private static final long HASH_OFFSET = 0xEE6B28000000L;
    //40^9 + 40^8: first address after the hash addresses
    private static final long APPLICATION_OFFSET = 0xF46109000000L;

    private M17Address()
    {
        //Static utility class
    }

    /**
     * Decodes an address
     * @param address 48-bit value
     * @return callsign, a hash address (#NAME), @ALL for the broadcast address, a hexadecimal value for an address
     * reserved for applications, or an empty string for a reserved (invalid) address.
     */
    public static String decode(long address)
    {
        if(address <= 0 || address == HASH_OFFSET || address > BROADCAST_VALUE)
        {
            return "";
        }
        else if(address == BROADCAST_VALUE)
        {
            return BROADCAST;
        }
        else if(address >= APPLICATION_OFFSET)
        {
            return String.format("0x%012X", address);
        }
        else if(address > HASH_OFFSET)
        {
            return "#" + decodeText(address - HASH_OFFSET);
        }

        return decodeText(address);
    }

    private static String decodeText(long value)
    {
        StringBuilder sb = new StringBuilder();

        while(value > 0)
        {
            sb.append(ALPHABET.charAt((int)(value % BASE)));
            value /= BASE;
        }

        return sb.toString();
    }
}
