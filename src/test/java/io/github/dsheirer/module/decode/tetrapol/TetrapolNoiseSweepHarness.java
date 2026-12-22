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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Development harness: adds white gaussian noise to a TETRAPOL baseband recording at a sweep of carrier to noise
 * ratios (measured in a 10 kHz bandwidth) and compares the valid frame counts of the symbol detectors.
 *
 * Environment: TETRAPOL_RECORDING (path), TETRAPOL_SWEEP=true to run as a unit test.
 */
public class TetrapolNoiseSweepHarness
{
    private static final double NOISE_BANDWIDTH = 10_000.0;
    private static final int[] CNR_DB = {30, 14, 12, 10, 9, 8, 7, 6, 5, 4};
    private static final int SEEDS = 4;
    private static final int BLOCK = 2048;

    @org.junit.jupiter.api.Test
    public void sweep() throws Exception
    {
        org.junit.jupiter.api.Assumptions.assumeTrue("true".equalsIgnoreCase(System.getenv("TETRAPOL_SWEEP")));
        String path = System.getenv().getOrDefault("TETRAPOL_RECORDING",
            "D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav");
        org.junit.jupiter.api.Assumptions.assumeTrue(new File(path).exists());
        main(new String[]{path});
    }

    public static void main(String[] args) throws Exception
    {
        List<float[]> iBlocks = new ArrayList<>();
        List<float[]> qBlocks = new ArrayList<>();
        double sampleRate;

        try(ComplexWaveSource source = new ComplexWaveSource(new File(args[0]), false))
        {
            source.setListener(buffer -> {
                Iterator<ComplexSamples> it = buffer.iterator();

                while(it.hasNext())
                {
                    ComplexSamples samples = it.next();
                    iBlocks.add(samples.i().clone());
                    qBlocks.add(samples.q().clone());
                }
            });
            source.start();
            sampleRate = source.getSampleRate();

            try
            {
                while(true)
                {
                    source.next(BLOCK, true);
                }
            }
            catch(IOException ioe)
            {
                //End of recording
            }
        }

        double power = 0;
        long count = 0;

        for(int b = 0; b < iBlocks.size(); b++)
        {
            for(int x = 0; x < iBlocks.get(b).length; x++)
            {
                power += iBlocks.get(b)[x] * iBlocks.get(b)[x] + qBlocks.get(b)[x] * qBlocks.get(b)[x];
            }

            count += iBlocks.get(b).length;
        }

        power /= count;
        System.out.println("Sample rate: " + sampleRate + " Samples: " + count + " Power: " + power);
        System.out.println("CNR(dB)  Detector  Valid frames per seed");

        for(int cnr : CNR_DB)
        {
            for(boolean equalizer : new boolean[]{false, true})
            {
                StringBuilder sb = new StringBuilder();
                int total = 0;

                for(int seed = 0; seed < SEEDS; seed++)
                {
                    int valid = decode(iBlocks, qBlocks, sampleRate, power, cnr, seed, equalizer);
                    total += valid;
                    sb.append(" ").append(valid);
                }

                System.out.printf("%5d    %-8s  %5d  [%s ]%n", cnr, equalizer ? "MLSE" : "Slicer", total,
                    sb.toString().trim());
            }
        }
    }

    private static int decode(List<float[]> iBlocks, List<float[]> qBlocks, double sampleRate, double power, int cnr,
                              int seed, boolean equalizer)
    {
        //Noise power across the full sample rate such that the noise in the measurement bandwidth gives the CNR
        double noisePower = power / Math.pow(10.0, cnr / 10.0) * (sampleRate / NOISE_BANDWIDTH);
        float sigma = (float)Math.sqrt(noisePower / 2.0);
        Random random = new Random(seed * 1000L + cnr);
        //Fixed scrambling code isolates the demodulator from the scrambling code acquisition time
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        config.setScramblingCode(Integer.parseInt(System.getenv().getOrDefault("TETRAPOL_SCR", "104")));
        TetrapolDecoder decoder = new TetrapolDecoder(config);
        decoder.getSymbolProcessor().setEqualizerEnabled(equalizer);
        int[] valid = new int[1];
        int[] block = new int[1];
        int[] lastBlock = {-1};
        boolean gaps = "true".equalsIgnoreCase(System.getenv("TETRAPOL_SWEEP_GAPS"));
        decoder.start();
        decoder.setMessageListener(message -> {});
        decoder.getMessageFramer().setFrameListener(frame -> {
            if(frame.isValid())
            {
                valid[0]++;

                if(gaps && block[0] - lastBlock[0] > 10)
                {
                    System.out.printf("  cnr %d seed %d eq %b: valid frames resume at %.2f s (previous %.2f s)%n", cnr, seed,
                        equalizer, block[0] * 2048.0 / sampleRate, lastBlock[0] * 2048.0 / sampleRate);
                }

                lastBlock[0] = block[0];
            }
        });
        decoder.setSampleRate(sampleRate);

        for(int b = 0; b < iBlocks.size(); b++)
        {
            float[] i = iBlocks.get(b).clone();
            float[] q = qBlocks.get(b).clone();

            for(int x = 0; x < i.length; x++)
            {
                i[x] += (float)random.nextGaussian() * sigma;
                q[x] += (float)random.nextGaussian() * sigma;
            }

            decoder.receive(new ComplexSamples(i, q, 0));
            block[0]++;
        }

        if(equalizer && seed == 0)
        {
            System.out.printf("  cnr %d taps: %.3f %.3f %.3f%n", cnr, decoder.getSymbolProcessor().getEqualizer().getPreviousTap(),
                decoder.getSymbolProcessor().getEqualizer().getCenterTap(), decoder.getSymbolProcessor().getEqualizer().getNextTap());
        }

        decoder.dispose();
        return valid[0];
    }
}
