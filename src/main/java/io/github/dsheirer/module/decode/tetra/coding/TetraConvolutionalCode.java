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

package io.github.dsheirer.module.decode.tetra.coding;

import java.util.Arrays;

/**
 * TETRA V+D 16-state rate 1/4 mother code punctured to rate 2/3 (EN 300 392-2 clause 8.2.3.1), as used by all of the
 * phase modulation signalling channels.  The encoder starts in the zero state and four tail bits return it to zero.
 *
 * Generators: G1 = 1 + D + D^4, G2 = 1 + D^2 + D^3 + D^4, G3 = 1 + D + D^2 + D^4, G4 = 1 + D + D^3 + D^4
 */
public class TetraConvolutionalCode
{
    private static final int STATES = 16;
    //Delay taps of each generator: bit n represents D^n
    private static final int[] GENERATORS = {0b10011, 0b11101, 0b10111, 0b11011};
    //Puncturing coefficients for rate 2/3: three of each eight mother code bits are transmitted
    private static final int[] PUNCTURE = {1, 2, 5};
    //Encoder output (4 bits, G1 = bit 0) indexed by (state << 1 | input bit)
    private static final int[] OUTPUT = new int[STATES * 2];

    static
    {
        for(int state = 0; state < STATES; state++)
        {
            for(int bit = 0; bit < 2; bit++)
            {
                //Register bit n holds the input delayed by n
                int register = (state << 1) | bit;
                int output = 0;

                for(int g = 0; g < GENERATORS.length; g++)
                {
                    output |= (Integer.bitCount(register & GENERATORS[g]) & 1) << g;
                }

                OUTPUT[register] = output;
            }
        }
    }

    private TetraConvolutionalCode()
    {
    }

    /**
     * Index into the mother code output for punctured (transmitted) bit j (1-based)
     */
    private static int motherIndex(int j)
    {
        int t = PUNCTURE.length;
        return 8 * ((j - 1) / t) + PUNCTURE[j - t * ((j - 1) / t) - 1] - 1;
    }

    /**
     * Encodes the type-2 bits (including tail bits) to the rate 2/3 type-3 bits
     * @param bits type-2
     * @return type-3 bits, 1.5 times the input length
     */
    public static boolean[] encode(boolean[] bits)
    {
        int[] mother = new int[bits.length * 4];
        int state = 0;

        for(int k = 0; k < bits.length; k++)
        {
            int register = (state << 1) | (bits[k] ? 1 : 0);

            for(int g = 0; g < 4; g++)
            {
                mother[4 * k + g] = (OUTPUT[register] >> g) & 1;
            }

            state = register & (STATES - 1);
        }

        boolean[] output = new boolean[bits.length * 3 / 2];

        for(int j = 1; j <= output.length; j++)
        {
            output[j - 1] = mother[motherIndex(j)] == 1;
        }

        return output;
    }

    /**
     * Soft decision Viterbi decode of rate 2/3 type-3 soft bits.
     * @param softBits where a positive value represents a one
     * @return type-2 bits, two thirds of the input length
     */
    public static boolean[] decode(float[] softBits)
    {
        int length = softBits.length * 2 / 3;
        float[] mother = new float[length * 4];

        for(int j = 1; j <= softBits.length; j++)
        {
            mother[motherIndex(j)] = softBits[j - 1];
        }

        float[] metrics = new float[STATES];
        float[] next = new float[STATES];
        //Surviving predecessor state's dropped (oldest) bit, one bit per state, per step
        int[] survivors = new int[length];
        float[] branch = new float[16];
        Arrays.fill(metrics, -Float.MAX_VALUE);
        metrics[0] = 0;

        for(int k = 0; k < length; k++)
        {
            for(int code = 0; code < 16; code++)
            {
                float value = 0;

                for(int g = 0; g < 4; g++)
                {
                    value += ((code >> g) & 1) == 1 ? mother[4 * k + g] : -mother[4 * k + g];
                }

                branch[code] = value;
            }

            int survivor = 0;

            for(int state = 0; state < STATES; state++)
            {
                //The two predecessors of this state differ in their oldest bit
                int bit = state & 1;
                int previous0 = state >> 1;
                int previous1 = previous0 | (STATES >> 1);
                float metric0 = metrics[previous0] + branch[OUTPUT[(previous0 << 1) | bit]];
                float metric1 = metrics[previous1] + branch[OUTPUT[(previous1 << 1) | bit]];

                if(metric1 > metric0)
                {
                    next[state] = metric1;
                    survivor |= 1 << state;
                }
                else
                {
                    next[state] = metric0;
                }
            }

            survivors[k] = survivor;
            float[] swap = metrics;
            metrics = next;
            next = swap;
        }

        //The tail bits terminate the trellis in the zero state
        boolean[] bits = new boolean[length];
        int state = 0;

        for(int k = length - 1; k >= 0; k--)
        {
            bits[k] = (state & 1) == 1;
            state = (state >> 1) | (((survivors[k] >> state) & 1) << 3);
        }

        return bits;
    }
}
