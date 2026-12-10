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

/**
 * DMR confirmed data block CRC-9 check (ETSI TS 102 361-1 B.3.10, masks in table B.21), against fixed blocks from two
 * other implementations and against blocks built by an independent encoder.
 */
public class CRCDMRCRC9Test
{
    private static final int[] LENGTHS = new int[]{96, 144, 192};
    private static final int[] MASKS = new int[]{CRCDMR.CRC9_MASK_RATE_1_2, CRCDMR.CRC9_MASK_RATE_3_4,
        CRCDMR.CRC9_MASK_RATE_1};

    /**
     * Confirmed data blocks (serial number, CRC-9, data) whose CRC-9 was computed by two separate DMR decoder
     * implementations, which agree: three each of rate 1/2 (96 bits), rate 3/4 (144 bits) and rate 1 (192 bits).
     */
    private static final String[][] REFERENCE_BLOCKS = new String[][]
        {
            {"0A3200000000000000000000", "743E6C892461F810A2A06879", "DE032BBB232E4271D3406DCC"},
            {"543E00000000000000000000000000000000", "BF27070AD590BE8277BD154AC2DFFB053E37",
             "28141385A5D313ACA9940E8CB2DFABF3C037"},
            {"9FD400000000000000000000000000000000000000000000",
             "08D005CE2BE83E109A9297ACF682EEB125ACAB8B6FD3A15E",
             "730A756BF2C9E5119DB29CD576EB690C9CF6B29614890FC8"}
        };

    /**
     * Independent CRC-9 by polynomial long division: M(x) is the data bits (block bits 16 to the end) followed by the
     * 7-bit serial number (block bits 0-6).  Remainder of x^9 M(x) divided by x^9 + x^6 + x^4 + x^3 + 1 (0x259), no
     * initial fill, inverted, XOR the data type mask.
     */
    private static int crc9(BinaryMessage block, int length, int mask)
    {
        int bits = length - 9;
        boolean[] dividend = new boolean[bits + 9];
        int pointer = 0;

        for(int x = 16; x < length; x++)
        {
            dividend[pointer++] = block.get(x);
        }

        for(int x = 0; x < 7; x++)
        {
            dividend[pointer++] = block.get(x);
        }

        for(int x = 0; x < bits; x++)
        {
            if(dividend[x])
            {
                for(int y = 0; y < 10; y++)
                {
                    dividend[x + y] ^= ((0x259 >> (9 - y)) & 1) == 1;
                }
            }
        }

        int remainder = 0;

        for(int x = bits; x < bits + 9; x++)
        {
            remainder = (remainder << 1) | (dividend[x] ? 1 : 0);
        }

        return remainder ^ 0x1FF ^ mask;
    }

    /**
     * Builds a confirmed data block with a random serial number and data and the CRC-9 in block bits 7-15.
     */
    private static BinaryMessage block(Random random, int length, int mask)
    {
        BinaryMessage block = new BinaryMessage(length);
        block.load(0, 7, random.nextInt(128));

        for(int x = 16; x < length; x++)
        {
            if(random.nextBoolean())
            {
                block.set(x);
            }
        }

        block.load(7, 9, crc9(block, length, mask));
        return block;
    }

    @Test
    void referenceBlocksPass()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            for(String hex: REFERENCE_BLOCKS[rate])
            {
                BinaryMessage block = BinaryMessage.loadHex(hex);
                assertEquals(LENGTHS[rate], block.size(), hex);
                assertEquals(CRC.PASSED, CRCDMR.checkCRC9(block, LENGTHS[rate], MASKS[rate]), hex);
                assertEquals(block.getInt(7, 15), crc9(block, LENGTHS[rate], MASKS[rate]), hex);
            }
        }
    }

    @Test
    void referenceBlocksFailWithTheOtherMasks()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            for(String hex: REFERENCE_BLOCKS[rate])
            {
                for(int other = 0; other < 3; other++)
                {
                    if(other != rate)
                    {
                        assertEquals(CRC.FAILED_CRC, CRCDMR.checkCRC9(BinaryMessage.loadHex(hex), LENGTHS[rate],
                            MASKS[other]), hex + " mask " + Integer.toHexString(MASKS[other]));
                    }
                }
            }
        }
    }

    @Test
    void validBlocksPass()
    {
        Random random = new Random(9);

        for(int rate = 0; rate < 3; rate++)
        {
            for(int x = 0; x < 200; x++)
            {
                BinaryMessage block = block(random, LENGTHS[rate], MASKS[rate]);
                assertEquals(CRC.PASSED, CRCDMR.checkCRC9(block, LENGTHS[rate], MASKS[rate]), block.toHexString());
            }
        }
    }

    @Test
    void singleBitErrorsFail()
    {
        Random random = new Random(10);

        for(int rate = 0; rate < 3; rate++)
        {
            for(int x = 0; x < 20; x++)
            {
                String hex = block(random, LENGTHS[rate], MASKS[rate]).toHexString();

                for(int bit = 0; bit < LENGTHS[rate]; bit++)
                {
                    BinaryMessage error = BinaryMessage.loadHex(hex);
                    error.flip(bit);
                    assertEquals(CRC.FAILED_CRC, CRCDMR.checkCRC9(error, LENGTHS[rate], MASKS[rate]),
                        hex + " bit " + bit);
                }
            }
        }
    }

    /**
     * A CRC-9 computed with the serial number first (the P25 order) does not pass, other than by chance.
     */
    @Test
    void serialNumberFirstFails()
    {
        Random random = new Random(11);
        int passed = 0;

        for(int x = 0; x < 200; x++)
        {
            BinaryMessage block = block(random, 144, CRCDMR.CRC9_MASK_RATE_3_4);
            int register = 0;

            for(int bit = 0; bit < 144; bit++)
            {
                if(bit < 7 || bit > 15)
                {
                    boolean feedback = ((register & 0x100) != 0) ^ block.get(bit);
                    register = (register << 1) & 0x1FF;
                    register ^= feedback ? 0x059 : 0;
                }
            }

            block.load(7, 9, register ^ 0x1FF ^ CRCDMR.CRC9_MASK_RATE_3_4);

            if(CRCDMR.checkCRC9(block, 144, CRCDMR.CRC9_MASK_RATE_3_4) == CRC.PASSED)
            {
                passed++;
            }
        }

        assertEquals(true, passed < 5, "Serial number first blocks passed: " + passed);
    }
}
