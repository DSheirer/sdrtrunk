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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class ChannelPlanTest
{
    /** Channel numbers that the recorded DART and Centerpoint Energy channels broadcast for themselves */
    @Test
    void recordedChannels()
    {
        int[][] channels = {{276, 855_137_500}, {286, 855_387_500}, {287, 855_412_500}, {296, 855_637_500},
            {306, 855_887_500}, {313, 856_062_500}, {320, 856_237_500}, {335, 856_612_500}, {345, 856_862_500},
            {360, 857_237_500}, {364, 857_337_500}, {378, 857_687_500}, {392, 858_037_500}, {444, 859_337_500}};

        for(int[] channel : channels)
        {
            assertEquals(channel[1], ChannelPlan.getFrequency(8, channel[0]));
        }
    }

    /** FCC plan: 25 kHz on both sides of the mutual aid channels, and otherwise 12.5 kHz up to channel 230 */
    @Test
    void lowerChannels()
    {
        int[][] channels = {{1, 851_012_500}, {2, 851_037_500}, {3, 851_050_000}, {38, 851_487_500}, {39, 851_512_500},
            {40, 851_537_500}, {77, 852_012_500}, {115, 852_512_500}, {153, 853_012_500}, {154, 853_037_500},
            {230, 853_987_500}, {231, 854_012_500}, {830, 868_987_500}};

        for(int[] channel : channels)
        {
            assertEquals(channel[1], ChannelPlan.getFrequency(8, channel[0]));
        }
    }

    @Test
    void unknownChannels()
    {
        assertEquals(0, ChannelPlan.getFrequency(8, 0));
        assertEquals(0, ChannelPlan.getFrequency(8, 831));
        assertEquals(0, ChannelPlan.getFrequency(0, 364));
        assertEquals("364", ChannelPlan.format(0, 364));
        assertEquals("364 (857.3375 MHz)", ChannelPlan.format(8, 364));
    }
}
