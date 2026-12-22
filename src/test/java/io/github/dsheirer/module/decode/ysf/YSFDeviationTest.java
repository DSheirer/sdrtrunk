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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.sync.YSFSyncDetector;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decodes modulated YSF frames across the range of transmitter deviation, from under-deviated to over-deviated.
 */
public class YSFDeviationTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final int BUFFER_LENGTH = 2048;
    private static final int FRAME_COUNT = 50;
    //Symbol levels, relative to the outer symbol, indexed by dibit value
    private static final double[] LEVELS = {1.0 / 3.0, 1.0, -1.0 / 3.0, -1.0};

    /**
     * Repeated voice frames as symbol levels
     */
    private static double[] symbols()
    {
        String frame = String.format("%010X", YSFSyncDetector.SYNC_PATTERN) + YSFTestVectors.KD0WY_DT1;
        double[] symbols = new double[frame.length() * 2 * FRAME_COUNT];

        for(int x = 0; x < symbols.length; x++)
        {
            int nibble = Character.digit(frame.charAt((x / 2) % frame.length()), 16);
            symbols[x] = LEVELS[x % 2 == 0 ? nibble >> 2 : nibble & 3];
        }

        return symbols;
    }

    /**
     * Frequency modulates the frames, with noise
     */
    private static float[][] modulate(double[] symbols, double deviation, double noise)
    {
        Random random = new Random(1);
        double samplesPerSymbol = SAMPLE_RATE / DecodeConfigYSF.SYMBOL_RATE;
        int length = (int)(symbols.length * samplesPerSymbol);
        float[][] samples = new float[2][length];
        double phase = 0.0;

        for(int x = 0; x < length; x++)
        {
            double time = x / samplesPerSymbol;
            int symbol = Math.min((int)time, symbols.length - 1);
            double fraction = time - symbol;
            double level = symbols[symbol];

            //Raised cosine transition over the first half of the symbol
            if(fraction < 0.5 && symbol > 0)
            {
                double weight = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * fraction);
                level = symbols[symbol - 1] + (level - symbols[symbol - 1]) * weight;
            }

            phase += 2.0 * Math.PI * deviation * level / SAMPLE_RATE;
            samples[0][x] = (float)(Math.cos(phase) + noise * random.nextGaussian());
            samples[1][x] = (float)(Math.sin(phase) + noise * random.nextGaussian());
        }

        return samples;
    }

    /**
     * Counts the valid YSF messages decoded from the samples
     */
    private static int decode(float[][] samples)
    {
        AtomicInteger valid = new AtomicInteger();
        YSFDecoder decoder = new YSFDecoder(new DecodeConfigYSF());
        decoder.setMessageListener((IMessage message) -> {
            if(message instanceof YSFMessage && message.isValid())
            {
                valid.incrementAndGet();
            }
        });
        decoder.setSampleRate(SAMPLE_RATE);
        decoder.start();

        for(int x = 0; x + BUFFER_LENGTH <= samples[0].length; x += BUFFER_LENGTH)
        {
            decoder.receive(new ComplexSamples(Arrays.copyOfRange(samples[0], x, x + BUFFER_LENGTH),
                Arrays.copyOfRange(samples[1], x, x + BUFFER_LENGTH), 1000L + (long)(x * 1000.0 / SAMPLE_RATE)));
        }

        decoder.stop();
        return valid.get();
    }

    @Test
    public void decodesAcrossDeviation()
    {
        for(double deviation: new double[]{810.0, 1350.0, 2700.0, 4100.0})
        {
            int valid = decode(modulate(symbols(), deviation, 0.05));
            //Each frame has a data and a voice message.  The boosted gain search starts after five frames, so allow
            //for losing the first ten
            assertTrue(valid >= 2 * (FRAME_COUNT - 10), "valid messages at " + deviation + " Hz deviation: " + valid);
        }
    }

    @Test
    public void noiseDoesNotDecode()
    {
        Random random = new Random(2);
        float[][] samples = new float[2][(int)(SAMPLE_RATE * 30)];

        for(int x = 0; x < samples[0].length; x++)
        {
            samples[0][x] = (float)random.nextGaussian();
            samples[1][x] = (float)random.nextGaussian();
        }

        assertEquals(0, decode(samples), "valid messages from noise");
    }
}
