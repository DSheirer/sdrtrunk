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

package io.github.dsheirer.module.decode.tetrapol.coding;

/**
 * Soft decision Viterbi decoder for the TETRAPOL rate 1/2, constraint length 3 convolutional code (PAS 0001-2 6.1.2,
 * 6.2.2):
 *
 * C(2j) = b(j) + b(j-1) + b(j-2)
 * C(2j+1) = b(j) + b(j-2)
 *
 * The first coded block of voice and data frames is cyclically encoded (tail-biting: the two initialization bits are
 * the final two bits of the block) and the second coded block of data frames starts and ends in the zero state.
 *
 * Soft values are positive for a 1 bit and negative for a 0 bit, with magnitude proportional to the confidence.
 */
public class Viterbi
{
    private static final int STATES = 4;
    private static final int TAIL_BITING_REPETITIONS = 3;
    //Expected coded bit pair (as +1/-1) for each state and input bit: [state][input][0|1]
    private static final float[][][] EXPECTED = new float[STATES][2][2];

    static
    {
        for(int state = 0; state < STATES; state++)
        {
            int previous1 = (state >> 1) & 1;
            int previous2 = state & 1;

            for(int input = 0; input < 2; input++)
            {
                EXPECTED[state][input][0] = ((input ^ previous1 ^ previous2) == 1) ? 1.0f : -1.0f;
                EXPECTED[state][input][1] = ((input ^ previous2) == 1) ? 1.0f : -1.0f;
            }
        }
    }

    private Viterbi()
    {
    }

    /**
     * Encodes the bits (used for re-encoding to measure the corrected bit count, and for testing).
     * @param bits to encode
     * @param tailBiting true to initialize the encoder with the final two bits, false to start in the zero state
     * @return coded bits, twice the input length
     */
    public static boolean[] encode(boolean[] bits, boolean tailBiting)
    {
        boolean[] coded = new boolean[bits.length * 2];
        boolean previous1 = tailBiting && bits[bits.length - 1];
        boolean previous2 = tailBiting && bits[bits.length - 2];

        for(int j = 0; j < bits.length; j++)
        {
            coded[2 * j] = bits[j] ^ previous1 ^ previous2;
            coded[2 * j + 1] = bits[j] ^ previous2;
            previous2 = previous1;
            previous1 = bits[j];
        }

        return coded;
    }

    /**
     * Decodes a zero-state terminated block.
     * @param soft coded soft bits
     * @param offset into the soft array of the first coded bit
     * @param length of the decoded block in bits (includes any zero tail bits)
     * @return decoded bits
     */
    public static boolean[] decodeTerminated(float[] soft, int offset, int length)
    {
        float[] metrics = {0, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        int[][] survivors = new int[length][STATES];
        run(soft, offset, length, 1, metrics, survivors);
        return traceback(survivors, 0, length, 0, length);
    }

    /**
     * Decodes a cyclically encoded (tail-biting) block by decoding the circularly repeated block and taking the
     * decisions of the middle repetition, where the trellis has converged.
     * @param soft coded soft bits
     * @param offset into the soft array of the first coded bit
     * @param length of the decoded block in bits
     * @return decoded bits
     */
    public static boolean[] decodeTailBiting(float[] soft, int offset, int length)
    {
        int total = length * TAIL_BITING_REPETITIONS;
        float[] metrics = new float[STATES];
        int[][] survivors = new int[total][STATES];
        run(soft, offset, length, TAIL_BITING_REPETITIONS, metrics, survivors);

        int best = 0;

        for(int state = 1; state < STATES; state++)
        {
            if(metrics[state] > metrics[best])
            {
                best = state;
            }
        }

        return traceback(survivors, best, total, length, length);
    }

    /**
     * Runs the add-compare-select across the (optionally repeated) block.
     */
    private static void run(float[] soft, int offset, int length, int repetitions, float[] metrics, int[][] survivors)
    {
        float[] next = new float[STATES];
        int step = 0;

        for(int repetition = 0; repetition < repetitions; repetition++)
        {
            for(int j = 0; j < length; j++)
            {
                float soft0 = soft[offset + 2 * j];
                float soft1 = soft[offset + 2 * j + 1];

                for(int nextState = 0; nextState < STATES; nextState++)
                {
                    int input = nextState >> 1;
                    int previous1 = nextState & 1;
                    int stateA = previous1 << 1;
                    int stateB = stateA | 1;
                    float[] expectedA = EXPECTED[stateA][input];
                    float[] expectedB = EXPECTED[stateB][input];
                    float metricA = metrics[stateA] + expectedA[0] * soft0 + expectedA[1] * soft1;
                    float metricB = metrics[stateB] + expectedB[0] * soft0 + expectedB[1] * soft1;

                    if(metricA >= metricB)
                    {
                        next[nextState] = metricA;
                        survivors[step][nextState] = stateA;
                    }
                    else
                    {
                        next[nextState] = metricB;
                        survivors[step][nextState] = stateB;
                    }
                }

                System.arraycopy(next, 0, metrics, 0, STATES);
                step++;
            }
        }
    }

    /**
     * Traces back the survivor path from the final state and extracts the decisions.
     * @param survivors path history
     * @param state final state
     * @param total steps in the path history
     * @param start first step to extract
     * @param length of the decisions to extract
     * @return decisions
     */
    private static boolean[] traceback(int[][] survivors, int state, int total, int start, int length)
    {
        boolean[] decisions = new boolean[length];

        for(int step = total - 1; step >= start; step--)
        {
            if(step < start + length)
            {
                decisions[step - start] = (state >> 1) == 1;
            }

            state = survivors[step][state];
        }

        return decisions;
    }

    /**
     * Counts the coded bits that differ between the re-encoded decisions and the hard decisions of the soft bits.
     * @param decoded bits
     * @param tailBiting encoding
     * @param soft coded soft bits
     * @param offset of the first coded bit
     * @return number of corrected bits
     */
    public static int countCorrections(boolean[] decoded, boolean tailBiting, float[] soft, int offset)
    {
        boolean[] coded = encode(decoded, tailBiting);
        int count = 0;

        for(int x = 0; x < coded.length; x++)
        {
            if(coded[x] != (soft[offset + x] > 0))
            {
                count++;
            }
        }

        return count;
    }
}
