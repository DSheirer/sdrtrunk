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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LLC frame check sequence (EN 300 392-2 annex C)
 */
public class TetraFrameCheckSequenceTest
{
    //For frames of 32 bits or more annex C is CRC-32/BZIP2, whose check value for "123456789" is 0xFC891918
    private static final int CHECK_VALUE = 0xFC891918;

    /**
     * ASCII "123456789" followed by room for the frame check sequence
     */
    private static CorrectedBinaryMessage checkFrame(int fcs)
    {
        byte[] text = "123456789".getBytes(StandardCharsets.US_ASCII);
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(text.length * 8 + 32);

        for(int x = 0; x < text.length * 8; x++)
        {
            if(((text[x / 8] >> (7 - (x % 8))) & 1) == 1)
            {
                message.set(x);
            }
        }

        for(int x = 0; x < 32; x++)
        {
            if(((fcs >> (31 - x)) & 1) == 1)
            {
                message.set(text.length * 8 + x);
            }
        }

        return message;
    }

    @Test
    void checkValue()
    {
        assertEquals(CHECK_VALUE, TetraFrameCheckSequence.calculate(checkFrame(0), 0, 72));
    }

    @Test
    void correctFrameCheckSequencePasses()
    {
        assertTrue(TetraFrameCheckSequence.check(checkFrame(CHECK_VALUE), 0, 72));
    }

    @Test
    void bitErrorFails()
    {
        CorrectedBinaryMessage message = checkFrame(CHECK_VALUE);
        message.flip(37);
        assertFalse(TetraFrameCheckSequence.check(message, 0, 72));
    }

    @Test
    void frameCheckSequenceErrorFails()
    {
        assertFalse(TetraFrameCheckSequence.check(checkFrame(CHECK_VALUE ^ 1), 0, 72));
    }

    @Test
    void missingFrameCheckSequenceFails()
    {
        assertFalse(TetraFrameCheckSequence.check(checkFrame(CHECK_VALUE), 0, 80));
    }

    /**
     * Annex C by polynomial long division: complement the first 32 bits (all of them in a shorter frame), append 32
     * zeros, divide by the generator polynomial and complement the remainder
     */
    private static int longDivision(boolean[] frame)
    {
        boolean[] generator = new boolean[33];

        for(int exponent: new int[]{32, 26, 23, 22, 16, 12, 11, 10, 8, 7, 5, 4, 2, 1, 0})
        {
            generator[32 - exponent] = true;
        }

        boolean[] dividend = new boolean[frame.length + 32];

        for(int x = 0; x < frame.length; x++)
        {
            dividend[x] = frame[x] ^ (x < 32);
        }

        for(int x = 0; x < frame.length; x++)
        {
            if(dividend[x])
            {
                for(int y = 0; y < 33; y++)
                {
                    dividend[x + y] ^= generator[y];
                }
            }
        }

        int remainder = 0;

        for(int x = 0; x < 32; x++)
        {
            remainder = (remainder << 1) | (dividend[frame.length + x] ? 1 : 0);
        }

        return ~remainder;
    }

    @Test
    void emptyFrame()
    {
        assertEquals(0xFFFFFFFF, TetraFrameCheckSequence.calculate(new CorrectedBinaryMessage(0), 0, 0));
    }

    @Test
    void singleBitFrames()
    {
        //A 0 is complemented to 1, so the remainder is x^32 mod G(x): the generator without its x^32 term
        assertEquals(~0x04C11DB7, TetraFrameCheckSequence.calculate(new CorrectedBinaryMessage(1), 0, 1));
        CorrectedBinaryMessage one = new CorrectedBinaryMessage(1);
        one.set(0);
        assertEquals(0xFFFFFFFF, TetraFrameCheckSequence.calculate(one, 0, 1));
    }

    @Test
    void shortAndLongFramesFollowAnnexC()
    {
        Random random = new Random(392);

        for(int length: new int[]{0, 1, 7, 20, 31, 32, 33, 44, 100, 255})
        {
            boolean[] frame = new boolean[length];
            //Offset by 3 bits to check a frame that doesn't start at the beginning of the message
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(length + 3);

            for(int x = 0; x < length; x++)
            {
                frame[x] = random.nextBoolean();

                if(frame[x])
                {
                    message.set(x + 3);
                }
            }

            assertEquals(longDivision(frame), TetraFrameCheckSequence.calculate(message, 3, length + 3),
                "length " + length);
        }
    }
}
