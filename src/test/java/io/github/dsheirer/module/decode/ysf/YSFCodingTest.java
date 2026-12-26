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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.ysf.coding.AmbeFrameBuilder;
import io.github.dsheirer.module.decode.ysf.coding.YSFCRC;
import io.github.dsheirer.module.decode.ysf.coding.YSFChannelCoding;
import io.github.dsheirer.module.decode.ysf.coding.YSFGolay24;
import io.github.dsheirer.module.decode.ysf.coding.YSFWhitening;
import java.util.Random;
import jmbe.binary.BinaryFrame;
import jmbe.frame.CorrectedAMBEFrame;
import org.junit.jupiter.api.Test;

/**
 * YSF error control coding: Golay, whitening, CRC and the AMBE+2 frame rebuilt from V/D mode 2 voice parameters.
 */
public class YSFCodingTest
{
    @Test
    void golay24CorrectsUpToThreeErrors()
    {
        Random random = new Random(1572);

        for(int data = 0; data < 4096; data++)
        {
            int codeword = YSFGolay24.encode24(data);
            int errors = random.nextInt(4);
            int corrupted = codeword;

            while(Integer.bitCount(corrupted ^ codeword) < errors)
            {
                corrupted ^= 1 << random.nextInt(24);
            }

            YSFGolay24.Result result = YSFGolay24.decode24(corrupted);
            assertTrue(result.correctable(), "Data " + data + " errors " + errors);
            assertEquals(data, result.data());
            assertEquals(errors, result.errors());
        }
    }

    @Test
    void golay23CorrectsUpToThreeErrors()
    {
        Random random = new Random(1573);

        for(int data = 0; data < 4096; data++)
        {
            int codeword = YSFGolay24.encode23(data);
            int errors = random.nextInt(4);
            int corrupted = codeword;

            while(Integer.bitCount(corrupted ^ codeword) < errors)
            {
                corrupted ^= 1 << random.nextInt(23);
            }

            YSFGolay24.Result result = YSFGolay24.decode23(corrupted);
            assertTrue(result.correctable(), "Data " + data + " errors " + errors);
            assertEquals(data, result.data());
        }
    }

    @Test
    void whiteningSequenceStartsWithKnownBytes()
    {
        //PN9 (x^9 + x^5 + 1), seed 0x1C9: first bytes 0x93 0xD7 0x51
        int value = 0;

        for(int x = 0; x < 24; x++)
        {
            value = (value << 1) | (YSFWhitening.get(x) ? 1 : 0);
        }

        assertEquals(0x93D751, value);
    }

    @Test
    void whiteningIsSelfInverse()
    {
        CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex("0123456789ABCDEF0123456789ABCDEF01234567");
        String original = message.toHexString();
        YSFWhitening.apply(message, 0, YSFWhitening.MAX_LENGTH);
        assertFalse(original.equals(message.toHexString()));
        YSFWhitening.apply(message, 0, YSFWhitening.MAX_LENGTH);
        assertEquals(original, message.toHexString());
    }

    @Test
    void crcDetectsBitErrors()
    {
        YSFChannelCoding.Decoded fich = YSFChannelCoding.decodeFICH(
            CorrectedBinaryMessage.loadHex(YSFTestVectors.KD0WY_SOURCE), null);
        assertTrue(fich.valid());
        assertTrue(YSFCRC.check(fich.message(), 0, YSFChannelCoding.FICH_CONTENT_LENGTH - 16));

        for(int x = 0; x < YSFChannelCoding.FICH_CONTENT_LENGTH; x++)
        {
            CorrectedBinaryMessage corrupted = new CorrectedBinaryMessage(fich.message());
            corrupted.flip(x);
            assertFalse(YSFCRC.check(corrupted, 0, YSFChannelCoding.FICH_CONTENT_LENGTH - 16), "Bit " + x);
        }
    }

    @Test
    void ambeFrameRoundTripsThroughJmbe()
    {
        Random random = new Random(49);

        for(int x = 0; x < 1000; x++)
        {
            int a = random.nextInt(1 << 12);
            int b = random.nextInt(1 << 12);
            int c = random.nextInt(1 << 25);
            CorrectedAMBEFrame frame = CorrectedAMBEFrame.correct(AmbeFrameBuilder.build(a, b, c));
            assertEquals(0, frame.getErrorCountTotal());
            assertEquals(a, read(frame.getC0(), 12));
            assertEquals(b, read(frame.getC1(), 12));
            assertEquals(c, (read(frame.getC2(), 11) << 14) | read(frame.getC3(), 14));
        }
    }

    /**
     * Reads the leading bits of the frame, MSB first.
     */
    private static int read(BinaryFrame frame, int length)
    {
        int value = 0;

        for(int x = 0; x < length; x++)
        {
            value = (value << 1) | (frame.get(x) ? 1 : 0);
        }

        return value;
    }
}
