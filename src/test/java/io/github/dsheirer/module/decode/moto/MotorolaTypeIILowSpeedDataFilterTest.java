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
package io.github.dsheirer.module.decode.moto;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests the low-speed data filter for analog voice on Motorola Type II traffic channels.
 */
class MotorolaTypeIILowSpeedDataFilterTest
{
    private static final double SAMPLE_RATE = 8000.0;

    /**
     * Level in dB of a tone of the frequency after the filter, relative to the tone that went in.
     */
    private static double response(double frequency)
    {
        MotorolaTypeIILowSpeedDataFilter filter = new MotorolaTypeIILowSpeedDataFilter();
        double power = 0;
        int counted = 0;

        //Audio arrives in buffers.  The first second lets the filter settle.
        for(int buffer = 0; buffer < 20; buffer++)
        {
            float[] audio = new float[800];

            for(int x = 0; x < audio.length; x++)
            {
                audio[x] = (float)Math.sin(2.0 * Math.PI * frequency * (buffer * audio.length + x) / SAMPLE_RATE);
            }

            float[] filtered = filter.filter(audio);

            if(buffer >= 10)
            {
                for(float sample : filtered)
                {
                    power += sample * sample;
                    counted++;
                }
            }
        }

        return 10.0 * Math.log10(power / counted / 0.5);
    }

    @Test
    void theLowSpeedDataIsRemoved()
    {
        for(double frequency : new double[]{75.0, 150.0, 225.0, 250.0})
        {
            assertTrue(response(frequency) < -50.0, frequency + " Hz was " + response(frequency) + " dB");
        }
    }

    @Test
    void theVoiceIsNotChanged()
    {
        for(double frequency : new double[]{350.0, 500.0, 1000.0, 2000.0, 3000.0})
        {
            assertTrue(Math.abs(response(frequency)) < 0.2, frequency + " Hz was " + response(frequency) + " dB");
        }
    }
}
