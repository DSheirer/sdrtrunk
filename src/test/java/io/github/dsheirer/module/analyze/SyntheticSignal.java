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

package io.github.dsheirer.module.analyze;

import java.util.Random;

/**
 * Synthetic baseband test signals: pulse-shaped PSK, continuous phase FSK and noise, with a carrier offset and white
 * Gaussian noise at an SNR measured in the symbol rate bandwidth.
 */
public class SyntheticSignal
{
    /**
     * Modulations
     */
    public enum Type
    {
        BPSK,
        QPSK,
        PSK8,
        PI4_DQPSK,
        OQPSK,
        MSK,
        GMSK,
        FSK2,
        C4FM,
        NOISE
    }

    /**
     * Root raised cosine roll-off of the PSK signals
     */
    private static final double ROLL_OFF = 0.35;
    private static final int PULSE_SPAN = 8;

    /**
     * Generates a signal
     * @param type of modulation
     * @param sampleRate in Hertz
     * @param baudRate in symbols per second
     * @param carrierOffset in Hertz
     * @param snrDb in the symbol rate bandwidth, or positive infinity for no noise
     * @param samples to generate
     * @param seed of the random symbols and noise
     * @return interleaved I and Q arrays: [0] I, [1] Q
     */
    public static float[][] generate(Type type, double sampleRate, double baudRate, double carrierOffset, double snrDb,
                                     int samples, long seed)
    {
        Random random = new Random(seed);
        double[] i = new double[samples];
        double[] q = new double[samples];
        double samplesPerSymbol = sampleRate / baudRate;
        int symbols = (int)Math.ceil(samples / samplesPerSymbol) + 2 * PULSE_SPAN + 2;

        switch(type)
        {
            case BPSK, QPSK, PSK8, PI4_DQPSK, OQPSK -> linear(type, random, i, q, samplesPerSymbol, symbols);
            case MSK, GMSK, FSK2, C4FM -> frequency(type, random, i, q, sampleRate, baudRate, symbols);
            case NOISE -> {}
        }

        //Normalize to unit power, apply the carrier offset and add noise
        double power = 0.0;

        for(int x = 0; x < samples; x++)
        {
            power += i[x] * i[x] + q[x] * q[x];
        }

        power = type == Type.NOISE ? 0.0 : power / samples;
        double scale = power > 0 ? 1.0 / Math.sqrt(power) : 0.0;

        //Noise power in the sample rate bandwidth for the SNR in the symbol rate bandwidth
        double noisePower = type == Type.NOISE ? 1.0 : (Double.isInfinite(snrDb) ? 0.0 :
            Math.pow(10.0, -snrDb / 10.0) * sampleRate / baudRate);
        double sigma = Math.sqrt(noisePower / 2.0);
        float[][] result = new float[2][samples];

        for(int x = 0; x < samples; x++)
        {
            double angle = 2.0 * Math.PI * carrierOffset * x / sampleRate;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double re = i[x] * scale;
            double im = q[x] * scale;
            result[0][x] = (float)(re * cos - im * sin + sigma * random.nextGaussian());
            result[1][x] = (float)(re * sin + im * cos + sigma * random.nextGaussian());
        }

        return result;
    }

    /**
     * Root raised cosine pulse-shaped linear modulation
     */
    private static void linear(Type type, Random random, double[] i, double[] q, double samplesPerSymbol, int symbols)
    {
        double[] symbolI = new double[symbols];
        double[] symbolQ = new double[symbols];
        double phase = 0.0;

        for(int k = 0; k < symbols; k++)
        {
            switch(type)
            {
                case BPSK -> phase = Math.PI * random.nextInt(2);
                case QPSK, OQPSK -> phase = Math.PI / 4.0 + Math.PI / 2.0 * random.nextInt(4);
                case PSK8 -> phase = Math.PI / 4.0 * random.nextInt(8);
                case PI4_DQPSK -> phase += Math.PI / 4.0 + Math.PI / 2.0 * random.nextInt(4);
                default -> {}
            }

            symbolI[k] = Math.cos(phase);
            symbolQ[k] = Math.sin(phase);
        }

        double qDelay = type == Type.OQPSK ? 0.5 : 0.0;

        for(int x = 0; x < i.length; x++)
        {
            double t = x / samplesPerSymbol + PULSE_SPAN;
            int center = (int)Math.floor(t);

            for(int k = Math.max(0, center - PULSE_SPAN); k <= Math.min(symbols - 1, center + PULSE_SPAN); k++)
            {
                i[x] += symbolI[k] * rrc(t - k);
                q[x] += symbolQ[k] * rrc(t - k - qDelay);
            }
        }
    }

    /**
     * Continuous phase frequency modulation: MSK (h = 0.5, rectangular), GMSK (h = 0.5, Gaussian filtered with
     * BT = 0.25, as TETRAPOL), 2FSK (h = 1, raised cosine shaped) and C4FM (levels of +/- 600 and 1800 Hz at 4800 baud,
     * raised cosine shaped)
     */
    private static void frequency(Type type, Random random, double[] i, double[] q, double sampleRate,
                                  double baudRate, int symbols)
    {
        double[] levels = switch(type)
        {
            case MSK, GMSK -> new double[]{-baudRate / 4.0, baudRate / 4.0};
            case FSK2 -> new double[]{-baudRate / 2.0, baudRate / 2.0};
            default -> new double[]{-1800.0 * baudRate / 4800.0, -600.0 * baudRate / 4800.0,
                600.0 * baudRate / 4800.0, 1800.0 * baudRate / 4800.0};
        };

        double[] symbolFrequency = new double[symbols];

        for(int k = 0; k < symbols; k++)
        {
            symbolFrequency[k] = levels[random.nextInt(levels.length)];
        }

        double samplesPerSymbol = sampleRate / baudRate;
        double phase = 0.0;
        //Gaussian filter standard deviation in samples for BT = 0.25
        double sigma = Math.sqrt(Math.log(2.0)) / (2.0 * Math.PI * 0.25) * samplesPerSymbol;
        int span = (int)Math.ceil(3.0 * sigma);

        for(int x = 0; x < i.length; x++)
        {
            double t = x / samplesPerSymbol;
            int k = (int)Math.floor(t);
            double frequency = symbolFrequency[k];

            if(type == Type.GMSK)
            {
                double sum = 0.0;
                double weight = 0.0;

                for(int y = -span; y <= span; y++)
                {
                    int symbol = Math.clamp((long)Math.floor((x + y) / samplesPerSymbol), 0, symbols - 1);
                    double g = Math.exp(-0.5 * y * y / (sigma * sigma));
                    sum += g * symbolFrequency[symbol];
                    weight += g;
                }

                frequency = sum / weight;
            }
            else if(type != Type.MSK)
            {
                //Raised cosine transition over the first half of the symbol
                double fraction = t - k;

                if(fraction < 0.5 && k > 0)
                {
                    double weight = 0.5 - 0.5 * Math.cos(Math.PI * fraction * 2.0);
                    frequency = symbolFrequency[k - 1] + (frequency - symbolFrequency[k - 1]) * weight;
                }
            }

            i[x] = Math.cos(phase);
            q[x] = Math.sin(phase);
            phase += 2.0 * Math.PI * frequency / sampleRate;
        }
    }

    /**
     * Root raised cosine pulse at a time in symbols
     */
    private static double rrc(double t)
    {
        double beta = ROLL_OFF;

        if(Math.abs(t) > PULSE_SPAN)
        {
            return 0.0;
        }

        if(Math.abs(t) < 1E-9)
        {
            return 1.0 - beta + 4.0 * beta / Math.PI;
        }

        if(Math.abs(Math.abs(t) - 1.0 / (4.0 * beta)) < 1E-9)
        {
            return beta / Math.sqrt(2.0) * ((1.0 + 2.0 / Math.PI) * Math.sin(Math.PI / (4.0 * beta)) +
                (1.0 - 2.0 / Math.PI) * Math.cos(Math.PI / (4.0 * beta)));
        }

        double numerator = Math.sin(Math.PI * t * (1.0 - beta)) + 4.0 * beta * t * Math.cos(Math.PI * t * (1.0 + beta));
        double denominator = Math.PI * t * (1.0 - Math.pow(4.0 * beta * t, 2.0));
        return numerator / denominator;
    }
}
