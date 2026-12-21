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

package io.github.dsheirer.module.decode.tetrapol.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;

/**
 * Utility for parsing TETRAPOL ADR (address) information elements (PAS 0001-3-2) from a binary message on demand.
 *
 * The first octet contains the LI (list indicator, another address follows) bit and the CNA (coding of numbering and
 * addressing) field.  CNA 0 is a 1 octet not significant address, CNA 1 is an RFSI address of 9 BCD digits in 5 octets
 * and CNA 3 is a PABX address with a length nibble followed by the digits.
 */
public class AddressField
{
    public static final int CNA_NOT_SIGNIFICANT = 0;
    public static final int CNA_RFSI = 1;
    public static final int CNA_X400 = 2;
    public static final int CNA_PABX = 3;
    public static final int CNA_FUNCTIONAL = 4;
    public static final int CNA_LONG = 5;
    public static final int CNA_BINARY = 6;
    public static final int CNA_ESCAPED_CODE = 7;

    private AddressField()
    {
    }

    private static int nibble(BinaryMessage message, int offset)
    {
        return message.getInt(offset, offset + 3);
    }

    /**
     * Indicates if another address follows this address.
     * @param message containing the address
     * @param offset bit offset of the address
     */
    public static boolean hasNext(BinaryMessage message, int offset)
    {
        return offset < message.size() && message.get(offset);
    }

    /**
     * CNA (coding of numbering and addressing)
     */
    public static int getCna(BinaryMessage message, int offset)
    {
        return message.getInt(offset + 1, offset + 3);
    }

    /**
     * Length of the address in bits.
     */
    public static int getLength(BinaryMessage message, int offset)
    {
        return switch(getCna(message, offset))
        {
            case CNA_RFSI -> 40;
            case CNA_PABX -> 8 + ((nibble(message, offset + 4) + 1) / 2) * 8;
            default -> 8;
        };
    }

    /**
     * Indicates if the address is a valid RFSI address of decimal digits that fits within the message.
     */
    public static boolean isRfsi(BinaryMessage message, int offset)
    {
        if(offset + 40 > message.size() || getCna(message, offset) != CNA_RFSI)
        {
            return false;
        }

        for(int x = 0; x < 9; x++)
        {
            if(nibble(message, offset + 4 + x * 4) > 9)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * RFSI address value as the 9 digit decimal number RRRFSSIII.
     */
    public static int getRfsi(BinaryMessage message, int offset)
    {
        int value = 0;

        for(int x = 0; x < 9; x++)
        {
            value = value * 10 + nibble(message, offset + 4 + x * 4);
        }

        return value;
    }

    /**
     * Radio identifier for an RFSI address, or null.
     */
    public static TetrapolRadioIdentifier getRadio(BinaryMessage message, int offset, boolean from)
    {
        if(isRfsi(message, offset))
        {
            int value = getRfsi(message, offset);
            return from ? TetrapolRadioIdentifier.createFrom(value) : TetrapolRadioIdentifier.createTo(value);
        }

        return null;
    }

    /**
     * Formats the address for display.
     */
    public static String format(BinaryMessage message, int offset)
    {
        if(offset + 8 > message.size())
        {
            return "-";
        }

        int cna = getCna(message, offset);

        switch(cna)
        {
            case CNA_NOT_SIGNIFICANT:
                return "NOT SIGNIFICANT";
            case CNA_RFSI:
                if(offset + 40 > message.size())
                {
                    return "RFSI:-";
                }

                if(isRfsi(message, offset))
                {
                    return TetrapolRadioIdentifier.format(getRfsi(message, offset));
                }

                StringBuilder hex = new StringBuilder("RFSI:");

                for(int x = 0; x < 9; x++)
                {
                    hex.append(Integer.toHexString(nibble(message, offset + 4 + x * 4)).toUpperCase());
                }

                return hex.toString();
            case CNA_PABX:
                int length = nibble(message, offset + 4);
                StringBuilder pabx = new StringBuilder("PABX:");

                for(int x = 0; x < length && offset + 8 + x * 4 + 4 <= message.size(); x++)
                {
                    pabx.append(nibble(message, offset + 8 + x * 4));
                }

                return pabx.toString();
            default:
                return "CNA:" + cna;
        }
    }
}
