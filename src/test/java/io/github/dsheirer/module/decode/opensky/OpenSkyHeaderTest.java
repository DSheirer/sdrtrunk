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
package io.github.dsheirer.module.decode.opensky;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSkyHeaderTest
{
    /** Header symbols 5 to 74 of a type B slot on DART 856.0625 MHz */
    private static final String HEADER_B = "3022031230002321213032223130310311030111312320100301021000023030300020";
    /** Header symbols 5 to 74 of a type A slot in the alternate format, with sync symbol 11 at -3 */
    private static final String HEADER_A_ALTERNATE =
        "0022030231002223000110223320031232303121213012210020322332023103121101";

    private static int[] slot(String header)
    {
        int[] levels = OpenSkyTestSignal.slots(1, 5);

        for(int x = 0; x < header.length(); x++)
        {
            levels[OpenSkyHeader.START + x] = header.charAt(x) - '0';
        }

        return levels;
    }

    private static void assertHeader(String expected, OpenSkyHeader header)
    {
        for(int x = 0; x < expected.length(); x++)
        {
            assertEquals(expected.charAt(x) - '0', header.getLevel(OpenSkyHeader.START + x), "symbol " +
                (OpenSkyHeader.START + x));
        }
    }

    @Test
    void decodesReceivedHeader()
    {
        OpenSkyHeader header = OpenSkyHeader.decode(slot(HEADER_B));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('B', header.getSlotType());
        assertFalse(header.isAlternateFormat());
        //Symbol 31 is +1 (digit 2) and symbol 30 is -1 (digit 1)
        assertEquals(9, header.getSuperframeSlot());
        assertHeader(HEADER_B, header);
    }

    @Test
    void decodesSlotType()
    {
        //A type A slot differs only at symbols 5, 40 and 41
        char[] a = HEADER_B.toCharArray();

        for(int position : new int[]{5, 40, 41})
        {
            a[position - OpenSkyHeader.START] = (char)('0' + (3 - (a[position - OpenSkyHeader.START] - '0')));
        }

        OpenSkyHeader header = OpenSkyHeader.decode(slot(new String(a)));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('A', header.getSlotType());
        assertEquals(9, header.getSuperframeSlot());
    }

    @Test
    void decodesAlternateFormat()
    {
        OpenSkyHeader header = OpenSkyHeader.decode(slot(HEADER_A_ALTERNATE));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('A', header.getSlotType());
        assertTrue(header.isAlternateFormat());
        //Symbol 31 is +1 (digit 3) and symbol 30 is +3 (digit 2)
        assertEquals(14, header.getSuperframeSlot());
    }

    @Test
    void correctsSymbolErrors()
    {
        Random random = new Random(7);
        //Data symbols that carry changing bits
        int[] data = {11, 14, 15, 18, 21, 22, 23, 24, 25, 26, 28, 29, 30, 31, 32};

        for(int trial = 0; trial < 50; trial++)
        {
            int[] levels = slot(HEADER_B);
            Set<Integer> changed = new HashSet<>();

            //One level step of error in each of MAX_DISTANCE symbols: 2 in data symbols with changing bits, the rest in
            //other symbols, since the decoder corrects at most 3 data symbols
            while(changed.size() < OpenSkyHeader.MAX_DISTANCE)
            {
                int position = changed.size() < 2 ? data[random.nextInt(data.length)] :
                    OpenSkyHeader.START + random.nextInt(OpenSkyHeader.LENGTH);

                if(changed.size() >= 2 && java.util.Arrays.stream(data).anyMatch(d -> d == position))
                {
                    continue;
                }

                if(changed.add(position))
                {
                    int level = levels[position];
                    levels[position] = level == 0 || (level < 3 && random.nextBoolean()) ? level + 1 : level - 1;
                }
            }

            OpenSkyHeader header = OpenSkyHeader.decode(levels);
            assertTrue(header.isValid(), "trial " + trial);
            assertEquals(OpenSkyHeader.MAX_DISTANCE, header.getDistance(), "trial " + trial);
            assertHeader(HEADER_B, header);
        }
    }

    @Test
    void rejectsRandomContent()
    {
        for(int seed = 0; seed < 20; seed++)
        {
            assertFalse(OpenSkyHeader.decode(OpenSkyTestSignal.slots(1, seed)).isValid());
        }
    }

    @Test
    void activeCall()
    {
        //Headers of voice slots, each with a voice packet that has the same call number
        assertCall("0022030231002223000010213300303202203102312020303132300310210232200012", 1, 2101);
        assertCall("0022030230002223000200222022112013003122112300301013010221030120000211", 10, 2101);
        assertEquals(0, OpenSkyHeader.decode(slot(HEADER_B)).getCallNumber(), "Idle");
    }

    private static void assertCall(String levels, int number, int group)
    {
        OpenSkyHeader header = OpenSkyHeader.decode(slot(levels));
        assertTrue(header.isValid());
        assertEquals(number, header.getCallNumber());
        assertEquals(group, header.getGroup());
    }

    @Test
    void messageShowsHeader()
    {
        OpenSkyMessage message = new OpenSkyMessage(0, slot(HEADER_B), 0, false);
        assertTrue(message.toString().startsWith("OPENSKY SLOT B SF:09 "), message.toString());
        assertFalse(message.toString().contains("HEADER"), message.toString());
    }
}
