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
package io.github.dsheirer.edac;

import io.github.dsheirer.bits.BinaryMessage;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P25 confirmed data block CRC-9 check (TIA-102.BAAA-B 5.4.2), against blocks built by an independent encoder.
 */
public class CRCP25CRC9Test
{
    /**
     * Independent bitwise CRC-9: remainder of x^9 M(x) divided by x^9 + x^6 + x^4 + x^3 + 1, no initial fill,
     * inverted.  M(x) is the 7-bit serial number (block bits 0-6) followed by the 16 data octets (block bits 16-143).
     */
    private static int crc9(BinaryMessage block)
    {
        int register = 0;

        for(int x = 0; x < 144; x++)
        {
            if(x >= 7 && x <= 15)
            {
                continue;
            }

            boolean feedback = ((register & 0x100) != 0) ^ block.get(x);
            register = (register << 1) & 0x1FF;

            if(feedback)
            {
                register ^= 0x059;
            }
        }

        return register ^ 0x1FF;
    }

    /**
     * Builds a confirmed data block with a random serial number and data octets and the CRC-9 placed MSB first in
     * block bits 7-15.
     */
    private static BinaryMessage block(Random random)
    {
        BinaryMessage block = new BinaryMessage(144);
        block.setInt(random.nextInt(128), new int[]{0, 1, 2, 3, 4, 5, 6});

        for(int x = 16; x < 144; x++)
        {
            if(random.nextBoolean())
            {
                block.set(x);
            }
        }

        block.load(7, 9, crc9(block));
        return block;
    }

    @Test
    void checksumTableHoldsTheBitSyndromes()
    {
        assertEquals(135, CRCP25.CRC9_CHECKSUMS.length);
        int zeroBlockCRC = crc9(new BinaryMessage(144));

        for(int x = 0; x < 135; x++)
        {
            BinaryMessage block = new BinaryMessage(144);
            block.set(x < 7 ? x : x + 9);
            assertEquals(crc9(block) ^ zeroBlockCRC, CRCP25.CRC9_CHECKSUMS[x], "Block bit " + (x < 7 ? x : x + 9));
        }
    }

    @Test
    void validBlocksPass()
    {
        Random random = new Random(9);
        int[] parityCounts = new int[2];

        for(int x = 0; x < 200; x++)
        {
            BinaryMessage block = block(random);
            parityCounts[(block.get(0, 7).cardinality() + block.get(16, 144).cardinality()) & 1]++;
            String hex = block.toHexString();
            assertEquals(CRC.PASSED, CRCP25.checkCRC9(block, 0), hex);
            assertEquals(hex, block.toHexString(), hex);
        }

        assertEquals(200, parityCounts[0] + parityCounts[1]);
        assertTrue(parityCounts[0] > 50, "Blocks with an even number of set bits: " + parityCounts[0]);
        assertTrue(parityCounts[1] > 50, "Blocks with an odd number of set bits: " + parityCounts[1]);
    }

    @Test
    void singleBitErrorsAndInvertedCRCFail()
    {
        Random random = new Random(10);

        for(int x = 0; x < 50; x++)
        {
            BinaryMessage block = block(random);
            String hex = block.toHexString();

            for(int bit = 0; bit < 144; bit++)
            {
                BinaryMessage error = BinaryMessage.loadHex(hex);
                error.flip(bit);
                assertEquals(CRC.FAILED_CRC, CRCP25.checkCRC9(error, 0), hex + " bit " + bit);
            }

            BinaryMessage inverted = BinaryMessage.loadHex(hex);
            inverted.load(7, 9, inverted.getInt(7, 15) ^ 0x1FF);
            assertEquals(CRC.FAILED_CRC, CRCP25.checkCRC9(inverted, 0), hex + " inverted CRC");
        }
    }

    @Test
    void blockAtOffset()
    {
        BinaryMessage block = block(new Random(11));
        BinaryMessage message = new BinaryMessage(150);
        message.load(6, block);
        assertEquals(CRC.PASSED, CRCP25.checkCRC9(message, 6));
        message.flip(6 + 20);
        assertEquals(CRC.FAILED_CRC, CRCP25.checkCRC9(message, 6));
    }
}
