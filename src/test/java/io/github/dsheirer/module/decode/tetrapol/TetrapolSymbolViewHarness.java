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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;

/**
 * Development harness: prints a histogram of the symbol values that the decoder sends to the symbol view, in units of
 * PI/2, for the slicer and the MLSE equalizer, while the decoder is frame synchronized.
 *
 * Environment: TETRAPOL_RECORDING (path), TETRAPOL_SYMBOL_VIEW=true to run as a unit test.
 */
public class TetrapolSymbolViewHarness
{
    private static final float BIN_WIDTH = 0.1f;
    private static final int BINS = 44;

    @org.junit.jupiter.api.Test
    public void histogram() throws Exception
    {
        org.junit.jupiter.api.Assumptions.assumeTrue("true".equalsIgnoreCase(System.getenv("TETRAPOL_SYMBOL_VIEW")));
        String path = System.getenv().getOrDefault("TETRAPOL_RECORDING",
            "D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav");
        org.junit.jupiter.api.Assumptions.assumeTrue(new File(path).exists());
        main(new String[]{path});
    }

    public static void main(String[] args) throws Exception
    {
        for(boolean equalizer : new boolean[]{false, true})
        {
            int[] histogram = new int[BINS];
            TetrapolDecoder decoder = new TetrapolDecoder(new DecodeConfigTetrapol());
            decoder.getSymbolProcessor().setEqualizerEnabled(equalizer);
            decoder.setMessageListener(message -> {});
            decoder.start();
            decoder.setSymbolListener(symbol -> {
                if(decoder.getFrameSynchronizer().isSynchronized())
                {
                    int bin = (int)Math.floor(symbol / (Math.PI / 2.0) / BIN_WIDTH) + BINS / 2;
                    histogram[Math.clamp(bin, 0, BINS - 1)]++;
                }
            });

            try(ComplexWaveSource source = new ComplexWaveSource(new File(args[0]), false))
            {
                source.setListener(buffer -> {
                    Iterator<ComplexSamples> it = buffer.iterator();

                    while(it.hasNext())
                    {
                        decoder.receive(it.next());
                    }
                });
                source.start();
                decoder.setSampleRate(source.getSampleRate());

                while(true)
                {
                    source.next(2048, true);
                }
            }
            catch(IOException ioe)
            {
                //End of recording
            }

            decoder.dispose();
            int max = 1;

            for(int count : histogram)
            {
                max = Math.max(max, count);
            }

            System.out.println((equalizer ? "MLSE" : "Slicer") + " symbol view histogram (units of PI/2):");

            for(int bin = 0; bin < BINS; bin++)
            {
                System.out.printf("%5.1f %6d %s%n", (bin - BINS / 2) * BIN_WIDTH, histogram[bin],
                    "#".repeat(histogram[bin] * 60 / max));
            }
        }
    }
}
