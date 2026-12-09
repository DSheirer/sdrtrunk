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

package io.github.dsheirer.module.decode.tetra.message.dmo;

/**
 * Addressing from the DMO MAC header that applies to a layer 3 message
 * @param destination SSI, or zero
 * @param source SSI, or zero
 * @param mni mobile network identity (MCC 10 bits, MNC 14 bits), or zero
 * @param messageType DMO message type value
 * @param encryptionState air interface encryption state, where zero is clear
 * @param destinationType destination address type: a true SSI or a pseudo SSI
 * @param sourceType source address type: a true SSI, or a pseudo SSI that the DM-MS chose at random for the
 * transaction when it doesn't send its own ISSI (EN 300 396-3 clause 8.4.7.7)
 */
public record DmAddressing(int destination, int source, int mni, int messageType, int encryptionState,
                           DmAddressType destinationType, DmAddressType sourceType)
{
    /**
     * Addressing with true SSI destination and source addresses
     */
    public DmAddressing(int destination, int source, int mni, int messageType, int encryptionState)
    {
        this(destination, source, mni, messageType, encryptionState, DmAddressType.TRUE_SSI, DmAddressType.TRUE_SSI);
    }

    /**
     * Indicates if the source address is a pseudo SSI rather than the DM-MS's own ISSI
     */
    public boolean isPseudoSource()
    {
        return sourceType == DmAddressType.PSEUDO_SSI;
    }

    /**
     * Appends an address to a message description, labelled with its type when it isn't a true SSI
     * @param label for a true SSI, e.g. FROM
     */
    public static void describe(StringBuilder sb, String label, int address, DmAddressType type)
    {
        if(type == DmAddressType.TRUE_SSI || type == null)
        {
            sb.append(' ').append(label).append(':').append(address);
        }
        else
        {
            sb.append(' ').append(label).append(' ').append(type).append(':').append(address);
        }
    }

    public int mcc()
    {
        return mni >> 14;
    }

    public int mnc()
    {
        return mni & 0x3FFF;
    }

    /**
     * DM colour code used to scramble traffic and full slot signalling (EN 300 396-3 clause 8.2.4): the 6 least
     * significant bits of the mobile network identity followed by the source address
     */
    public int colourCode()
    {
        return ((mni & 0x3F) << 24) | (source & 0xFFFFFF);
    }
}
