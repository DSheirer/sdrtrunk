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

package io.github.dsheirer.module.decode.p25.phase1.message.ldu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1TestEncoder;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlOpcode;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.reference.Vendor;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests LDU1 decoding of the link control word: RS(24,12,13) encoded hex bits, each encoded with Hamming(10,6,3)
 * (TIA-102.BAAA-B).  A Hamming word with detected but uncorrectable errors is a Reed-Solomon erasure.
 */
public class LDU1MessageTest
{
    private static final int NAC = 0x293;
    //Emergency, encrypted, priority 5
    private static final int SERVICE_OPTIONS = 0xC5;
    private static final int TALKGROUP = 20001;
    private static final int SOURCE = 0x789ABC;

    /**
     * Link control hex bits 0-23: group voice channel user (standard format), then the Reed-Solomon parity.
     */
    public static int[] getHexBits()
    {
        CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);
        lc.load(0, 8, 0x40);
        lc.load(16, 8, SERVICE_OPTIONS);
        lc.load(32, 16, TALKGROUP);
        lc.load(48, 24, SOURCE);

        int[] data = new int[12];

        for(int x = 0; x < 12; x++)
        {
            data[x] = lc.getInt(x * 6, x * 6 + 5);
        }

        return P25P1TestEncoder.encodeReedSolomon(data, 12);
    }

    /**
     * Group voice channel user link control word fields.
     */
    public static void assertLinkControl(LinkControlWord lcw, boolean terminator, String label)
    {
        assertTrue(lcw.isValid(), label);
        assertEquals(Vendor.STANDARD, lcw.getVendor(), label);
        assertEquals(LinkControlOpcode.GROUP_VOICE_CHANNEL_USER, lcw.getOpcode(), label);
        assertFalse(lcw.isEncrypted(), label);
        LCGroupVoiceChannelUser user = assertInstanceOf(LCGroupVoiceChannelUser.class, lcw, label);
        VoiceServiceOptions serviceOptions = user.getServiceOptions();
        assertTrue(serviceOptions.isEmergency(), label);
        assertTrue(serviceOptions.isEncrypted(), label);
        assertEquals(5, serviceOptions.getPriority(), label);
        assertFalse(user.isExtensionRequired(), label);
        assertEquals(TALKGROUP, user.getGroupAddress().getValue(), label);
        assertEquals(SOURCE, user.getSourceAddress().getValue(), label);
        assertEquals(terminator, user.isTerminator(), label);
    }

    private static void assertFields(LDU1Message ldu1, String label)
    {
        LinkControlWord lcw = ldu1.getLinkControlWord();
        assertLinkControl(lcw, false, label);
        List<Identifier> identifiers = ldu1.getIdentifiers();
        assertEquals(3, identifiers.size(), label);
        assertEquals(NAC, ldu1.getNAC().getValue(), label);
        assertTrue(identifiers.contains(ldu1.getNAC()), label);
        assertTrue(identifiers.containsAll(lcw.getIdentifiers()), label);
    }

    private static LDU1Message getLDU1(CorrectedBinaryMessage message)
    {
        return new LDU1Message(message, NAC, 0L);
    }

    /**
     * Two data bit errors (bits 0 and 2, syndrome 5) that Hamming(10,6,3) detects but can't correct.
     */
    public static void addDetectedErrors(CorrectedBinaryMessage message, int word)
    {
        int start = P25P1TestEncoder.LDU_WORD_STARTS[word];
        message.flip(start);
        message.flip(start + 2);
    }

    /**
     * Two data bit errors (bits 0 and 1, syndrome 3) that Hamming(10,6,3) miscorrects into a third data bit error, so
     * the hex bit is wrong and isn't detected.
     */
    public static void addMiscorrectedErrors(CorrectedBinaryMessage message, int word)
    {
        int start = P25P1TestEncoder.LDU_WORD_STARTS[word];
        message.flip(start);
        message.flip(start + 1);
    }

    @Test
    public void decodesEveryField()
    {
        LDU1Message ldu1 = getLDU1(P25P1TestEncoder.ldu(getHexBits()));
        assertFields(ldu1, "clean");
        assertEquals(0, ldu1.getMessage().getCorrectedBitCount());
    }

    @Test
    public void correctsSixErrorsWithoutErasures()
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

        for(int word = 0; word < 6; word++)
        {
            addMiscorrectedErrors(message, word * 4);
        }

        assertFields(getLDU1(message), "six undetected hex bit errors");
    }

    /**
     * Eleven detected words are more hex bit errors than the errors-only decoder corrects (6), and within the erasure
     * capability with one parity symbol to spare (11 <= 12 - 1).
     */
    @Test
    public void correctsElevenDetectedWordsAsErasures()
    {
        for(int first = 0; first <= 13; first++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

            for(int word = first; word < first + 11; word++)
            {
                addDetectedErrors(message, word);
            }

            assertFields(getLDU1(message), "eleven erasures from word " + first);
        }
    }

    private static CorrectedBinaryMessage getMessage(int[] errorWords, int[] erasureWords)
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

        for(int word : errorWords)
        {
            addMiscorrectedErrors(message, word);
        }

        for(int word : erasureWords)
        {
            addDetectedErrors(message, word);
        }

        return message;
    }

    /**
     * Undetected hex bit errors and erasures that leave one parity symbol to spare: 2 x 3 + 5 = 11 and 2 x 4 + 3 = 11.
     */
    @Test
    public void correctsErrorsAndErasures()
    {
        assertFields(getLDU1(getMessage(new int[]{1, 9, 20}, new int[]{0, 4, 11, 15, 23})),
                "three errors and five erasures");
        assertFields(getLDU1(getMessage(new int[]{1, 7, 13, 20}, new int[]{4, 11, 23})),
                "four errors and three erasures");
    }

    /**
     * Undetected hex bit errors and erasures that use all of the parity symbols (2 x 3 + 6 = 12 and 2 x 4 + 4 = 12) are
     * rejected rather than decoded.
     */
    @Test
    public void rejectsErrorsAndErasuresWithoutParityToSpare()
    {
        assertFalse(getLDU1(getMessage(new int[]{1, 9, 20}, new int[]{0, 4, 11, 15, 18, 23})).getLinkControlWord()
                .isValid(), "three errors and six erasures");
        assertFalse(getLDU1(getMessage(new int[]{1, 7, 13, 20}, new int[]{4, 11, 17, 23})).getLinkControlWord()
                .isValid(), "four errors and four erasures");
    }

    /**
     * Twelve erasures leave no parity symbol to check the decode and thirteen are beyond the code.  Both are rejected
     * rather than decoded.
     */
    @Test
    public void rejectsErasuresWithoutParityToSpare()
    {
        for(int count = 12; count <= 13; count++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

            for(int word = 0; word < count; word++)
            {
                addDetectedErrors(message, word * 24 / count);
            }

            assertFalse(getLDU1(message).getLinkControlWord().isValid(), count + " erasures");
        }
    }

    /**
     * Five undetected hex bit errors and three erasures (2 x 5 + 3 = 13) are beyond the code.
     */
    @Test
    public void rejectsErrorsAndErasuresBeyondCapability()
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

        for(int word : new int[]{0, 5, 10, 15, 20})
        {
            addMiscorrectedErrors(message, word);
        }

        for(int word : new int[]{2, 12, 22})
        {
            addDetectedErrors(message, word);
        }

        assertFalse(getLDU1(message).getLinkControlWord().isValid());
    }
}
