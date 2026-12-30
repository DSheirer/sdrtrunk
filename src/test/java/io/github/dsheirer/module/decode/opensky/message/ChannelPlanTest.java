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
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

public class ChannelPlanTest
{
    @Test
    void compactChannelDescriptors()
    {
        for(int type = 0; type <= 255; type++)
        {
            int words = type % 8;
            assertEquals(words == 1 || words == 2 ? type / 8 : -1, ChannelPlan.getBand(type));
            assertEquals(words == 1 ? 3 : 5, ChannelPlan.descriptorLength(type));
        }
    }

    @Test
    void frequencyBandRanges()
    {
        assertEquals(39, Arrays.stream(FrequencyBandPlan.values()).mapToInt(plan -> plan.getRanges().size()).sum());

        for(int channel = 1; channel <= 830; channel++)
        {
            //Independent FCC reference using the five mutual-aid channels.
            int steps = channel - 1;
            for(int mutualAid : new int[]{1, 39, 77, 115, 153})
            {
                steps += channel >= mutualAid && mutualAid > 1 ? 1 : 0;
                steps += channel > mutualAid ? 1 : 0;
            }
            long forward = channel >= 231 ? 854_012_500L + 25_000L * (channel - 231) :
                851_012_500L + 12_500L * steps;
            assertEquals(new FrequencyBandPlan.Frequencies(forward, forward - 45_000_000),
                FrequencyBandPlan.lookup(8, channel), "channel " + channel);
        }

        assertEquals(new FrequencyBandPlan.Frequencies(935_012_500, 896_012_500), FrequencyBandPlan.lookup(7, 1));
        assertEquals(new FrequencyBandPlan.Frequencies(769_006_250, 799_006_250), FrequencyBandPlan.lookup(15, 1));
        assertNull(FrequencyBandPlan.lookup(8, 831));
        assertNull(FrequencyBandPlan.lookup(12, 1));
        assertNull(FrequencyBandPlan.lookup(4, 480));
    }

    @Test
    void bandNumbers()
    {
        for(FrequencyBandPlan plan : FrequencyBandPlan.values())
        {
            assertEquals(plan, FrequencyBandPlan.fromValue(plan.getBand()));
        }

        assertEquals(FrequencyBandPlan.BAND_800_REBANDED, FrequencyBandPlan.fromValue(8));
        assertEquals(FrequencyBandPlan.UNKNOWN, FrequencyBandPlan.fromValue(12));
        assertNull(FrequencyBandPlan.UNKNOWN.getFrequencies(1));
    }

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
    void frequencyBands()
    {
        //Band, channel, forward Hz and reverse Hz at one reference point per plan.
        int[][] examples = {
            {0, 364, 860_087_500, 815_087_500}, {1, 600, 865_987_500, 820_987_500},
            {2, 1, 851_000_000, 806_000_000}, {3, 1, 764_012_500, 794_012_500},
            {4, 481, 773_012_500, 803_012_500}, {5, 1, 764_012_500, 803_012_500},
            {6, 481, 773_012_500, 794_012_500}, {7, 1, 935_012_500, 896_012_500},
            {8, 231, 854_012_500, 809_012_500}, {9, 1, 470_012_500, 473_012_500},
            {10, 2, 470_018_750, 473_018_750}, {11, 2, 470_037_500, 473_037_500},
            {14, 949, 774_937_500, 804_937_500}, {15, 949, 774_931_250, 804_931_250}
        };

        for(int[] example : examples)
        {
            assertEquals(example[2], ChannelPlan.getFrequency(example[0], example[1]));
            assertEquals(example[3], ChannelPlan.getReverseFrequency(example[0], example[1]));
        }

        assertEquals("1 (769.00625 MHz)", ChannelPlan.format(15, 1));
        assertEquals("364 (860.0875 MHz)", ChannelPlan.format(0, 364));
        assertEquals(0, ChannelPlan.getReverseFrequency(7, 400));
    }

    @Test
    void unknownChannels()
    {
        assertEquals(0, ChannelPlan.getFrequency(8, 0));
        assertEquals(0, ChannelPlan.getFrequency(8, 831));
        assertEquals(0, ChannelPlan.getFrequency(12, 364));
        assertEquals("364", ChannelPlan.format(13, 364));
        assertEquals("364 (857.3375 MHz)", ChannelPlan.format(8, 364));
    }
}
