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

package io.github.dsheirer.module.decode.m17.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Bit error rate test frame, which carries a PRBS9 pseudo-random sequence (x^9 + x^5 + 1).
 */
public class BERTFrame extends M17Message
{
    /**
     * Each bit error breaks the sequence relation at up to three bits.  Random content breaks about 94 of 188.
     */
    private static final int MAXIMUM_SEQUENCE_ERRORS = 30;

    /**
     * Constructs an instance
     * @param message with 197 bits
     * @param timestamp of the frame
     */
    public BERTFrame(CorrectedBinaryMessage message, long timestamp)
    {
        super(message, timestamp, isSequence(message));
    }

    /**
     * Indicates if the bits follow the pseudo-random sequence, and aren't all zeros
     */
    private static boolean isSequence(CorrectedBinaryMessage message)
    {
        int errors = 0;

        for(int x = 9; x < message.size(); x++)
        {
            if(message.get(x) != (message.get(x - 9) ^ message.get(x - 5)))
            {
                errors++;
            }
        }

        return errors <= MAXIMUM_SEQUENCE_ERRORS && message.cardinality() > message.size() / 4;
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.BERT;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("BIT ERROR RATE TEST - CODED BIT ERRORS:")
            .append(getMessage().getCorrectedBitCount()).append("/368").toString();
    }
}
