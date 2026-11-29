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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.encryption.EncryptionKeyIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.encryption.APCO25EncryptionKey;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1TestEncoder;
import io.github.dsheirer.module.decode.p25.reference.Encryption;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests LDU2 decoding of the encryption sync word: RS(24,16,9) encoded hex bits, each encoded with Hamming(10,6,3)
 * (TIA-102.BAAA-B).  A Hamming word with detected but uncorrectable errors is a Reed-Solomon erasure.
 */
public class LDU2MessageTest
{
    private static final int NAC = 0x293;
    private static final String MESSAGE_INDICATOR = "0123456789ABCDEF55";
    private static final int ALGORITHM = 0x84;
    private static final int KEY = 0xBEEF;

    /**
     * Encryption sync hex bits 0-23: 16 information hex bits followed by 8 Reed-Solomon parity hex bits.
     */
    private static int[] getHexBits()
    {
        BinaryMessage ess = new BinaryMessage(96);
        ess.load(0, 36, Long.parseLong(MESSAGE_INDICATOR.substring(0, 9), 16));
        ess.load(36, 36, Long.parseLong(MESSAGE_INDICATOR.substring(9), 16));
        ess.load(72, 8, ALGORITHM);
        ess.load(80, 16, KEY);

        int[] data = new int[16];

        for(int x = 0; x < 16; x++)
        {
            data[x] = ess.getInt(x * 6, x * 6 + 5);
        }

        return P25P1TestEncoder.encodeReedSolomon(data, 8);
    }

    private static LDU2Message getLDU2(CorrectedBinaryMessage message)
    {
        return new LDU2Message(message, NAC, 0L);
    }

    private static void assertFields(LDU2Message ldu2, String label)
    {
        EncryptionSyncParameters ess = ldu2.getEncryptionSyncParameters();
        assertTrue(ess.isValid(), label);
        assertEquals(MESSAGE_INDICATOR, ess.getMessageIndicator(), label);
        EncryptionKeyIdentifier key = ess.getEncryptionKey();
        assertEquals(ALGORITHM, key.getValue().getAlgorithm(), label);
        assertEquals(KEY, key.getValue().getKey(), label);
        assertEquals(Encryption.AES_256, ((APCO25EncryptionKey)key.getValue()).getEncryptionAlgorithm(), label);
        assertTrue(ess.isEncryptedAudio(), label);
        List<Identifier> identifiers = ldu2.getIdentifiers();
        assertEquals(2, identifiers.size(), label);
        assertEquals(NAC, ldu2.getNAC().getValue(), label);
        assertTrue(identifiers.contains(ldu2.getNAC()), label);
        assertTrue(identifiers.contains(key), label);
    }

    @Test
    public void decodesEveryField()
    {
        LDU2Message ldu2 = getLDU2(P25P1TestEncoder.ldu(getHexBits()));
        assertFields(ldu2, "clean");
        assertEquals(0, ldu2.getMessage().getCorrectedBitCount());
    }

    @Test
    public void correctsFourErrorsWithoutErasures()
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

        for(int word : new int[]{0, 7, 15, 23})
        {
            LDU1MessageTest.addMiscorrectedErrors(message, word);
        }

        assertFields(getLDU2(message), "four undetected hex bit errors");
    }

    /**
     * Six detected words are more hex bit errors than the errors-only decoder corrects (4), and within the erasure
     * capability with two parity symbols to spare (6 <= 8 - 2).
     */
    @Test
    public void correctsSixDetectedWordsAsErasures()
    {
        for(int first = 0; first <= 18; first++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

            for(int word = first; word < first + 6; word++)
            {
                LDU1MessageTest.addDetectedErrors(message, word);
            }

            assertFields(getLDU2(message), "six erasures from word " + first);
        }
    }

    /**
     * One undetected hex bit error and four erasures: 2 x 1 + 4 = 6 <= 8 - 2
     */
    @Test
    public void correctsErrorsAndErasures()
    {
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());
        LDU1MessageTest.addMiscorrectedErrors(message, 3);

        for(int word : new int[]{0, 10, 18, 21})
        {
            LDU1MessageTest.addDetectedErrors(message, word);
        }

        assertFields(getLDU2(message), "one error and four erasures");
    }

    /**
     * Seven erasures leave one parity symbol to check the decode, eight leave none and nine are beyond the code.  All
     * are rejected rather than decoded.
     */
    @Test
    public void rejectsErasuresWithoutParityToSpare()
    {
        for(int count = 7; count <= 9; count++)
        {
            CorrectedBinaryMessage message = P25P1TestEncoder.ldu(getHexBits());

            for(int word = 0; word < count; word++)
            {
                LDU1MessageTest.addDetectedErrors(message, word * 24 / count);
            }

            assertFalse(getLDU2(message).getEncryptionSyncParameters().isValid(), count + " erasures");
        }
    }
}
