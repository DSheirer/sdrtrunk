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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.BCH_40_28_EDACS;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;

/**
 * Creates EDACS frames for tests.
 */
public class EDACSTestFrames
{
    /**
     * EDACS Security Key (ESK) mask, positioned over the first 8 bits of a 28-bit word.
     */
    public static final int ESK_MASK = 0xA0 << 20;
    public static final int SAMPLES_PER_SYMBOL = 5;
    private static final int WORD_LENGTH = 40;
    private static final int PROVOICE_MARKER = 464;
    private static final int PROVOICE_INITIALIZATION_VECTOR = 64;

    /**
     * Creates the 240 bits of a control channel frame that follow the sync pattern: each 28-bit word with its 12
     * parity bits, sent three times with the second copy inverted.
     * @param word1 28-bit value of the first word
     * @param word2 28-bit value of the second word
     * @return frame
     */
    public static CorrectedBinaryMessage control(int word1, int word2)
    {
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(EDACSExtendedAddressingMessage.FRAME_LENGTH);
        int index = 0;

        for(int word : new int[]{word1, word2})
        {
            long codeword = ((long)word << 12) | BCH_40_28_EDACS.getParity(word);

            for(int copy = 0; copy < 3; copy++)
            {
                for(int x = 0; x < WORD_LENGTH; x++)
                {
                    boolean bit = ((codeword >> (WORD_LENGTH - 1 - x)) & 1) == 1;

                    if(bit != (copy == 1))
                    {
                        frame.set(index);
                    }

                    index++;
                }
            }
        }

        return frame;
    }

    /**
     * Converts bits to demodulated samples at 5 samples per symbol with a deviation of 1.0.
     * @param bits to convert
     * @param leadingSamples before the first bit, so that the symbols can start on any of the 5 sample phases
     * @param positiveOne true if a one bit is a positive deviation
     * @param offset to add to each sample, as a carrier offset does
     * @return samples
     */
    public static float[] samples(boolean[] bits, int leadingSamples, boolean positiveOne, float offset)
    {
        float[] samples = new float[leadingSamples + bits.length * SAMPLES_PER_SYMBOL];

        for(int x = 0; x < bits.length; x++)
        {
            for(int y = 0; y < SAMPLES_PER_SYMBOL; y++)
            {
                samples[leadingSamples + x * SAMPLES_PER_SYMBOL + y] = (bits[x] == positiveOne ? 1.0f : -1.0f) + offset;
            }
        }

        return samples;
    }

    /**
     * Creates a ProVoice frame with a marker and an initialization vector field value and no other content.
     * @param marker value
     * @param initializationVector value
     * @return frame
     */
    public static CorrectedBinaryMessage proVoice(int marker, long initializationVector)
    {
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FrameMessage.FRAME_LENGTH);

        for(int x = 0; x < 16; x++)
        {
            if(((marker >> (15 - x)) & 1) == 1)
            {
                frame.set(PROVOICE_MARKER + x);
            }
        }

        for(int x = 0; x < 64; x++)
        {
            if(((initializationVector >>> (63 - x)) & 1) == 1)
            {
                frame.set(PROVOICE_INITIALIZATION_VECTOR + x);
            }
        }

        return frame;
    }
}
