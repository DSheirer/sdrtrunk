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
package io.github.dsheirer.module.decode.nxdn.layer3.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.junit.jupiter.api.Test;

/**
 * Channel access information: DFA base frequency and step codes.
 */
public class ChannelAccessInformationTest
{
    private static final int OFFSET = 5;

    /**
     * Creates the field at a non-zero offset: RCN (1 bit), step (2 bits) and base frequency (3 bits).
     */
    private static ChannelAccessInformation cai(boolean dfa, int step, int base)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(16);
        if(dfa)
        {
            message.set(OFFSET);
        }
        message.load(OFFSET + 1, 2, step);
        message.load(OFFSET + 3, 3, base);
        return new ChannelAccessInformation(message, OFFSET);
    }

    @Test
    void baseFrequencies()
    {
        ChannelAccessInformation cai = cai(true, 3, 4);
        assertTrue(cai.isDFA());
        assertEquals(RadioChannelNotation.DIRECT_FREQUENCY_ASSIGNMENT, cai.getChannelNotation());
        assertEquals(3125, cai.getStepSize());
        assertEquals(750_000_000L, cai.getBaseFrequency());
        assertEquals(851_000_000L, cai.getFrequency(32320));

        assertEquals(100_000_000L, cai(true, 2, 1).getBaseFrequency());
        assertEquals(330_000_000L, cai(true, 2, 2).getBaseFrequency());
        assertEquals(400_000_000L, cai(true, 2, 3).getBaseFrequency());
        assertEquals(1250, cai(true, 2, 3).getStepSize());
        assertEquals(400_012_500L, cai(true, 2, 3).getFrequency(10));
    }

    @Test
    void noFrequencyWithoutFixedBaseAndStep()
    {
        //Reserved (0, 5, 6) or system definable (7) base frequency
        for(int base : new int[]{0, 5, 6, 7})
        {
            ChannelAccessInformation cai = cai(true, 3, base);
            assertEquals(0, cai.getBaseFrequency(), "Base code " + base);
            assertEquals(3125, cai.getStepSize(), "Base code " + base);
            assertEquals(0, cai.getFrequency(100), "Base code " + base);
        }

        //System definable step (00, 01)
        for(int step : new int[]{0, 1})
        {
            ChannelAccessInformation cai = cai(true, step, 3);
            assertEquals(0, cai.getStepSize(), "Step code " + step);
            assertEquals(400_000_000L, cai.getBaseFrequency(), "Step code " + step);
            assertEquals(0, cai.getFrequency(100), "Step code " + step);
        }

        //Channel mode
        ChannelAccessInformation cai = cai(false, 3, 4);
        assertFalse(cai.isDFA());
        assertTrue(cai.isChannel());
        assertEquals(RadioChannelNotation.CHANNEL, cai.getChannelNotation());
        assertEquals(0, cai.getStepSize());
        assertEquals(0, cai.getFrequency(100));
    }
}
