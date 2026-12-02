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

package io.github.dsheirer.module.decode.p25.phase1.message.tdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.edac.Golay24Test;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1TestEncoder;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1MessageTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests TDULC decoding of the link control word: RS(24,12,13) encoded hex bits, two hex bits in each Golay(24,12,8)
 * word (TIA-102.BAAA-B).  A Golay word with detected but uncorrectable errors makes both of its hex bits
 * Reed-Solomon erasures.
 */
public class TDULCMessageTest
{
    private static TDULCMessage getTDULC(CorrectedBinaryMessage message)
    {
        return new TDULCMessage(message, 0x293, 0L);
    }

    private static void assertFields(TDULCMessage tdulc, String label)
    {
        assertTrue(tdulc.isValid(), label);
        LDU1MessageTest.assertLinkControl(tdulc.getLinkControlWord(), true, label);
        assertEquals(tdulc.getLinkControlWord().getIdentifiers(), tdulc.getIdentifiers(), label);
        assertEquals(2, tdulc.getIdentifiers().size(), label);
    }

    /**
     * Four errors, two in each hex bit of the Golay word, which Golay(24,12,8) detects but can't correct.
     */
    private static void addDetectedErrors(CorrectedBinaryMessage message, int word)
    {
        int start = word * 24;
        message.flip(start);
        message.flip(start + 1);
        message.flip(start + 6);
        message.flip(start + 7);
    }

    @Test
    public void decodesEveryField()
    {
        TDULCMessage tdulc = getTDULC(P25P1TestEncoder.tdulc(LDU1MessageTest.getHexBits()));
        assertFields(tdulc, "clean");
        assertEquals(0, tdulc.getMessage().getCorrectedBitCount());
    }

    @Test
    public void correctsThreeErrorsInEveryGolayWord()
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.tdulc(LDU1MessageTest.getHexBits());

        for(int word = 0; word < 12; word++)
        {
            message.flip(word * 24);
            message.flip(word * 24 + 11);
            message.flip(word * 24 + 22);
        }

        TDULCMessage tdulc = getTDULC(message);
        assertFields(tdulc, "three errors in every word");
        assertEquals(36, tdulc.getMessage().getCorrectedBitCount());
    }

    /**
     * Replaces the Golay word with the codeword for a different first hex bit, an undetected hex bit error.
     */
    private static void addUndetectedError(CorrectedBinaryMessage message, int[] hexBits, int word)
    {
        message.load(word * 24, 24, Golay24Test.encode(((hexBits[word * 2] ^ 0x15) << 6) | hexBits[word * 2 + 1]));
    }

    /**
     * Five detected words are ten hex bit errors, more than the errors-only decoder corrects (6), and within the
     * erasure capability with one parity symbol to spare (10 <= 12 - 1).  Each detected word erases two hex bits, so
     * the erasure count is even and 2v + e is never 11: ten is the most that a TDULC decode with erasures uses.
     */
    @Test
    public void correctsFiveDetectedWordsAsErasures()
    {
        for(int first = 0; first <= 7; first++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.tdulc(LDU1MessageTest.getHexBits());

            for(int word = first; word < first + 5; word++)
            {
                addDetectedErrors(message, word);
            }

            assertFields(getTDULC(message), "five detected words from word " + first);
        }
    }

    private static CorrectedBinaryMessage getMessage(int errorWord, int[] detectedWords)
    {
        int[] hexBits = LDU1MessageTest.getHexBits();
        CorrectedBinaryMessage message = P25P1TestEncoder.tdulc(hexBits);
        addUndetectedError(message, hexBits, errorWord);

        for(int word : detectedWords)
        {
            addDetectedErrors(message, word);
        }

        return message;
    }

    /**
     * One undetected hex bit error and four detected words: 2 x 1 + 8 = 10 <= 12 - 1.
     */
    @Test
    public void correctsErrorsAndErasures()
    {
        assertFields(getTDULC(getMessage(6, new int[]{0, 2, 4, 8})), "one error and four detected words");
    }

    /**
     * One undetected hex bit error and five detected words: 2 x 1 + 10 = 12 uses every parity symbol and is rejected
     * rather than decoded.
     */
    @Test
    public void rejectsErrorsAndErasuresWithoutParityToSpare()
    {
        assertFalse(getTDULC(getMessage(6, new int[]{0, 2, 4, 8, 10})).isValid(), "one error and five detected words");
    }

    /**
     * Six detected words are twelve erasures, which use every parity symbol and leave nothing to check the decode, and
     * seven are beyond the code.  Both are rejected rather than decoded.
     */
    @Test
    public void rejectsErasuresWithoutParityToSpare()
    {
        for(int count = 6; count <= 7; count++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.tdulc(LDU1MessageTest.getHexBits());

            for(int word = 0; word < count; word++)
            {
                addDetectedErrors(message, word * 12 / count);
            }

            assertFalse(getTDULC(message).isValid(), count + " detected words");
        }
    }
}
