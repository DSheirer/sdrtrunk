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
package io.github.dsheirer.source.tuner.hackrf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.source.tuner.hackrf.HackRFTunerController.GainSplit;
import io.github.dsheirer.source.tuner.hackrf.HackRFTunerController.HackRFLNAGain;
import io.github.dsheirer.source.tuner.hackrf.HackRFTunerController.HackRFVGAGain;
import org.junit.jupiter.api.Test;

/**
 * HackRF gain ladder split of total gain between the LNA and VGA.
 */
class HackRFGainSplitTest
{
    @Test
    void everyTotalIsSplitLnaFirst()
    {
        int previousLna = 0;

        for(int total = 0; total <= 102; total += 2)
        {
            GainSplit split = HackRFTunerController.getGainSplit(total);
            assertEquals(total, split.total(), "total " + total);
            assertTrue(split.lna().getValue() >= previousLna, "LNA never drops as the total rises: " + total);
            //The LNA takes its largest step that fits, so the VGA only carries what the LNA can't
            assertTrue(split.lna() == HackRFLNAGain.GAIN_40 || split.vga().getValue() < 8, "LNA first: " + total);
            previousLna = split.lna().getValue();
        }
    }

    @Test
    void endsOfTheLadder()
    {
        assertEquals(new GainSplit(HackRFLNAGain.GAIN_0, HackRFVGAGain.GAIN_0), HackRFTunerController.getGainSplit(0));
        assertEquals(new GainSplit(HackRFLNAGain.GAIN_40, HackRFVGAGain.GAIN_0), HackRFTunerController.getGainSplit(40));
        assertEquals(new GainSplit(HackRFLNAGain.GAIN_40, HackRFVGAGain.GAIN_20), HackRFTunerController.getGainSplit(60));
        assertEquals(new GainSplit(HackRFLNAGain.GAIN_40, HackRFVGAGain.GAIN_62), HackRFTunerController.getGainSplit(102));
    }

    /**
     * VGA enum constant GAIN_23 has the value 24, so look-ups must go by value.
     */
    @Test
    void vgaGainOf24()
    {
        assertEquals(24, HackRFTunerController.getGainSplit(64).vga().getValue());
    }
}
