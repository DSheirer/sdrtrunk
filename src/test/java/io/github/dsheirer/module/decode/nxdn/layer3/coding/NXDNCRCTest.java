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
package io.github.dsheirer.module.decode.nxdn.layer3.coding;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.junit.jupiter.api.Test;

/**
 * Short CAC CRC-16 check.  As in every other CAC, the CRC covers every bit ahead of the checksum.  The decoded short CAC
 * is 126 bits (252 unpunctured bits in the 12x21 interleaver): 106 information bits, the 16-bit checksum at bit 106
 * and 4 tail bits.
 */
public class NXDNCRCTest
{
    /**
     * Creates a decoded CAC with a fixed pseudo-random information bit pattern and a valid checksum.
     */
    private static CorrectedBinaryMessage cac(int informationLength)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(informationLength + 20);
        int lfsr = 0x1D3;

        for(int x = 0; x < informationLength; x++)
        {
            lfsr = (lfsr >> 1) ^ ((lfsr & 1) == 1 ? 0x110 : 0);
            message.set(x, (lfsr & 1) == 1);
        }

        message.load(informationLength, 16, NXDNCRC.getChecksum(message, informationLength, 0xFFFF, 0x8000, 0x1021));
        return message;
    }

    @Test
    void shortCAC()
    {
        CorrectedBinaryMessage message = cac(106);
        assertTrue(NXDNCRC.checkShortCAC(message));

        //The tail bits are not covered
        message.flip(124);
        assertTrue(NXDNCRC.checkShortCAC(message));

        //An information bit error fails
        message.flip(51);
        assertFalse(NXDNCRC.checkShortCAC(message));
    }
}
