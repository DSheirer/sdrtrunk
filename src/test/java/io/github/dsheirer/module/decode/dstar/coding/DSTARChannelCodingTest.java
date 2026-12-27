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

package io.github.dsheirer.module.decode.dstar.coding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.dstar.DSTARTestSignal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * D-STAR header coding, scrambler and CRC
 */
public class DSTARChannelCodingTest
{
    private static float[] soft(boolean[] bits)
    {
        float[] soft = new float[bits.length];

        for(int x = 0; x < bits.length; x++)
        {
            soft[x] = bits[x] ? 1.0f : -1.0f;
        }

        return soft;
    }

    /**
     * The generated scrambler sequence matches the first bytes of the table in the MMDVM D-STAR receiver.
     */
    @Test
    void scramblerMatchesReference()
    {
        int[] reference = {0x70, 0x4F, 0x93, 0x40, 0x64, 0x74, 0x6D, 0x30, 0x2B};
        boolean[] sequence = DSTARChannelCoding.createScramblerSequence(reference.length * 8);

        for(int x = 0; x < sequence.length; x++)
        {
            assertEquals(((reference[x / 8] >> (x % 8)) & 1) == 1, sequence[x], "bit " + x);
        }
    }

    /**
     * Null slow data, as MMDVM transmits it, descrambles to the filler character.
     */
    @Test
    void slowDataDescramblesToFiller()
    {
        assertArrayEquals(new byte[]{0x66, 0x66, 0x66},
            DSTARChannelCoding.scrambleSlowData(new byte[]{0x16, 0x29, (byte)0xF5}));
    }

    /**
     * CRC-16/X-25 check value
     */
    @Test
    void crcCheckValue()
    {
        assertEquals(0x906E, DSTARChannelCoding.getCRC("123456789".getBytes(StandardCharsets.US_ASCII), 0, 9));
    }

    /**
     * Coded bits are transmitted by column of a 24 column matrix, as the MMDVM interleave table: the first bits of a
     * header of one input bit.  Input bit 0 set gives coded bits 0, 1 (both generators), 2 (first), 4 and 5 (both).
     */
    @Test
    void codedBitPositions()
    {
        byte[] data = new byte[DSTARChannelCoding.HEADER_BYTES];
        boolean[] zeros = DSTARChannelCoding.encodeHeader(data);
        data[0] = 1;
        boolean[] one = DSTARChannelCoding.encodeHeader(data);
        List<Integer> changed = new ArrayList<>();

        for(int x = 0; x < one.length; x++)
        {
            if(one[x] != zeros[x])
            {
                changed.add(x);
            }
        }

        assertEquals(List.of(0, 28, 56, 112, 140), changed);
    }

    @Test
    void headerDecodesWithBitErrors()
    {
        byte[] header = DSTARTestSignal.header();
        float[] symbols = soft(DSTARChannelCoding.encodeHeader(header));
        assertEquals(0, DSTARChannelCoding.decodeHeader(symbols).bitErrors());

        //A burst, which the interleaver spreads, and scattered errors
        for(int x = 100; x < 110; x++)
        {
            symbols[x] = -symbols[x];
        }

        for(int x = 200; x < 660; x += 45)
        {
            symbols[x] = -symbols[x];
        }

        DSTARChannelCoding.Header decoded = DSTARChannelCoding.decodeHeader(symbols);
        assertTrue(decoded.valid());
        assertArrayEquals(header, decoded.data());
        assertEquals(21, decoded.bitErrors());
    }

    @Test
    void noiseFailsTheHeaderCrc()
    {
        Random random = new Random(1);
        float[] symbols = new float[DSTARChannelCoding.HEADER_CODED_LENGTH];

        for(int x = 0; x < symbols.length; x++)
        {
            symbols[x] = (float)random.nextGaussian();
        }

        assertFalse(DSTARChannelCoding.decodeHeader(symbols).valid());
    }
}
