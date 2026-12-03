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

package io.github.dsheirer.module.decode.moto.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.junit.jupiter.api.Test;

class OutboundSignallingWordTest
{
    /**
     * Words received from a control channel: address, group flag, command and the checksum bits that the site sent.
     */
    private static final int[][] RECEIVED = {
        {0x81B0, 1, 0x0EE, 0x048},
        {0xCF0C, 0, 0x308, 0x2EE},
        {0x83FC, 0, 0x310, 0x349},
        {0x5B40, 1, 0x3C0, 0x26E},
        {0x98F3, 1, 0x308, 0x296},
        {0x198F, 1, 0x340, 0x1E3},
        {0x288E, 1, 0x30B, 0x00F},
        {0x1FD4, 0, 0x08E, 0x22A},
        {0xDC65, 0, 0x32C, 0x215},
        {0x261C, 0, 0x30B, 0x35F}};

    @Test
    void acceptsWordsReceivedFromAControlChannelAndParsesTheFields()
    {
        for(int[] received : RECEIVED)
        {
            //The frame that the test builds carries the checksum bits that the site sent, and the word accepts it
            assertEquals(received[3], Words.checksumBits(received[0], received[1] == 1, received[2]),
                String.format("address %04X command %03X", received[0], received[2]));
            OutboundSignallingWord word = Words.word(received[0], received[1] == 1, received[2]);
            assertTrue(word.isValid());
            assertEquals(received[0], word.getAddress());
            assertEquals(received[1] == 1, word.isGroup());
            assertEquals(received[2], word.getCommand());
            assertEquals(0, word.getMessage().getCorrectedBitCount());
        }
    }

    @Test
    void correctsOneInformationBit()
    {
        //Each information bit of the data and checksum in turn.  Bit 2x of the sequence is information bit x.
        for(int x = 0; x < 37; x++)
        {
            CorrectedBinaryMessage frame = Words.frame(0x81B0, true, 0x0EE);
            frame.flip(Words.index(2 * x));
            OutboundSignallingWord word = new OutboundSignallingWord(frame);
            assertTrue(word.isValid(), "information bit " + x);
            assertEquals(0x81B0, word.getAddress());
            assertEquals(0x0EE, word.getCommand());
            assertEquals(1, word.getMessage().getCorrectedBitCount());
        }
    }

    @Test
    void ignoresOneParityBitError()
    {
        CorrectedBinaryMessage frame = Words.frame(0x81B0, true, 0x0EE);
        frame.flip(Words.index(2 * 5 + 1));
        OutboundSignallingWord word = new OutboundSignallingWord(frame);
        assertTrue(word.isValid());
        assertEquals(0, word.getMessage().getCorrectedBitCount());
    }

    @Test
    void failsTheChecksumWhenTheErrorsAreNotCorrected()
    {
        //An information bit and both of the parity bits that cover it: the parity passes and the checksum does not
        CorrectedBinaryMessage frame = Words.frame(0x81B0, true, 0x0EE);
        frame.flip(Words.index(2 * 5));
        frame.flip(Words.index(2 * 5 + 1));
        frame.flip(Words.index(2 * 6 + 1));
        assertFalse(new OutboundSignallingWord(frame).isValid());
    }

    /**
     * Soft symbols of a frame: +/-1 for each bit
     */
    private static float[] soft(CorrectedBinaryMessage frame)
    {
        float[] soft = new float[OutboundSignallingWord.FRAME_LENGTH];

        for(int x = 0; x < soft.length; x++)
        {
            soft[x] = frame.get(x) ? 1.0f : -1.0f;
        }

        return soft;
    }

    @Test
    void softDecodesAFrameWithoutErrors()
    {
        for(int[] received : RECEIVED)
        {
            OutboundSignallingWord word = OutboundSignallingWord.decode(soft(Words.frame(received[0],
                received[1] == 1, received[2])));
            assertTrue(word.isValid());
            assertEquals(received[0], word.getAddress());
            assertEquals(received[1] == 1, word.isGroup());
            assertEquals(received[2], word.getCommand());
            assertEquals(0, word.getMessage().getCorrectedBitCount());
        }
    }

    @Test
    void softDecodeCorrectsWeakSymbolsThatTheHardDecodeCannot()
    {
        //An information bit and the parity bit after it are wrong: only one parity check fails, so the hard decision
        //decoder can't tell which bit is wrong.  The wrong symbols are weak, as noise makes them.
        CorrectedBinaryMessage frame = Words.frame(0x81B0, true, 0x0EE);
        float[] soft = soft(frame);
        int information = Words.index(2 * 5);
        int parity = Words.index(2 * 6 + 1);
        soft[information] = -0.2f * Math.signum(soft[information]);
        soft[parity] = -0.2f * Math.signum(soft[parity]);
        frame.flip(information);
        frame.flip(parity);
        assertFalse(new OutboundSignallingWord(frame).isValid());

        OutboundSignallingWord word = OutboundSignallingWord.decode(soft);
        assertTrue(word.isValid());
        assertEquals(0x81B0, word.getAddress());
        assertEquals(0x0EE, word.getCommand());
        assertEquals(2, word.getMessage().getCorrectedBitCount());
    }

    @Test
    void softDecodeCorrectsAnErrorInEachSpanOfTheCode()
    {
        //Errors in information bits that are apart from each other
        CorrectedBinaryMessage frame = Words.frame(0x5B40, true, 0x3C0);
        float[] soft = soft(frame);

        for(int x : new int[]{2, 9, 17, 25, 33})
        {
            soft[Words.index(2 * x)] = -soft[Words.index(2 * x)];
        }

        OutboundSignallingWord word = OutboundSignallingWord.decode(soft);
        assertTrue(word.isValid());
        assertEquals(0x5B40, word.getAddress());
        assertEquals(5, word.getMessage().getCorrectedBitCount());
    }

    @Test
    void missedWordMarkerIsNotValid()
    {
        assertFalse(OutboundSignallingWord.MISSED.isValid());
    }
}
