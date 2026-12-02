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
package io.github.dsheirer.edac;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * DMR CRC-CCITT check and single-bit correction with the data type CRC masks (ETSI TS 102 361-1 B.3.8, B.3.12).
 */
public class CRCDMRCCITTTest
{
    private static final int CSBK_MASK = 0xA5A5;

    /**
     * Data type CRC masks for the CRC-CCITT protected data types (ETSI TS 102 361-1 table B.21): PI header, CSBK, MBC
     * header, data header, unified single block data and the MBC last block (no mask).
     */
    private static final int[] MASKS = {0x6969, 0xA5A5, 0xAAAA, 0xCCCC, 0x3333, 0x0000};

    /**
     * CSBKs received from a DMR Tier III control channel that passed the CRC unchanged, six with an even and six with
     * an odd number of set message bits.
     */
    private static final String[] RECEIVED_CSBKS = {
        "BB10E10A213100000000A93C", "BB10E212113100000000EA13", "BE10C100000000000000357D",
        "BE10C2800100000000001351", "BE10E1400300000000005D19", "BE10E280030000000000E379",
        "BB10C10A213100000000D254", "BB10C21A112100000000068C", "BB10E29A112100000000D61D",
        "BE10C1400300000000002671", "BE10E1000000000000004E15", "BE10E2800100000000006839"
    };

    /**
     * Independent bitwise CRC-CCITT: remainder of M(x) * x^16 divided by x^16 + x^12 + x^5 + 1 with an initial
     * remainder of zero, inverted, XOR the data type CRC mask.
     */
    private static int crcCCITT(BinaryMessage message, int start, int length, int mask)
    {
        int register = 0;

        for(int x = start; x < start + length; x++)
        {
            boolean feedback = ((register & 0x8000) != 0) ^ message.get(x);
            register = (register << 1) & 0xFFFF;

            if(feedback)
            {
                register ^= 0x1021;
            }
        }

        return register ^ 0xFFFF ^ mask;
    }

    /**
     * Creates a random 96-bit message with the CRC-CCITT for the mask in bits 80-95.
     */
    private static CorrectedBinaryMessage message(Random random, int mask)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);

        for(int x = 0; x < 80; x++)
        {
            if(random.nextBoolean())
            {
                message.set(x);
            }
        }

        message.load(80, 16, crcCCITT(message, 0, 80, mask));
        return message;
    }

    @Test
    void receivedCSBKsMatchTheSpecificationCRC()
    {
        int[] parityCounts = new int[2];

        for(String hex : RECEIVED_CSBKS)
        {
            BinaryMessage message = BinaryMessage.loadHex(hex);
            assertEquals(96, message.size(), hex);
            assertEquals(crcCCITT(message, 0, 80, CSBK_MASK), message.getInt(80, 95), "Transmitted CRC of " + hex);
            parityCounts[message.get(0, 80).cardinality() & 1]++;
        }

        assertEquals(6, parityCounts[0], "CSBKs with an even number of set message bits");
        assertEquals(6, parityCounts[1], "CSBKs with an odd number of set message bits");
    }

    @Test
    void checksumTableHoldsTheBitSyndromes()
    {
        assertEquals(96, CRCDMR.CCITT_80_CHECKSUMS.length);
        int zeroMessageCRC = crcCCITT(new BinaryMessage(80), 0, 80, 0);

        for(int x = 0; x < 80; x++)
        {
            BinaryMessage message = new BinaryMessage(80);
            message.set(x);
            assertEquals(crcCCITT(message, 0, 80, 0) ^ zeroMessageCRC, CRCDMR.CCITT_80_CHECKSUMS[x], "Message bit " + x);
        }

        for(int x = 80; x < 96; x++)
        {
            assertEquals(1 << (95 - x), CRCDMR.CCITT_80_CHECKSUMS[x], "CRC bit " + x);
        }
    }

    @Test
    void receivedCSBKsPassWithTheCSBKMaskOnly()
    {
        for(String hex : RECEIVED_CSBKS)
        {
            CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
            assertEquals(0, CRCDMR.correctCCITT80(message, 0, 80, CSBK_MASK), hex);
            assertEquals(hex, message.toHexString(), hex);
            assertEquals(0, message.getCorrectedBitCount(), hex);

            //The inverted CSBK mask
            CorrectedBinaryMessage inverted = CorrectedBinaryMessage.loadHex(hex);
            assertEquals(2, CRCDMR.correctCCITT80(inverted, 0, 80, CSBK_MASK ^ 0xFFFF), hex);
            assertEquals(hex, inverted.toHexString(), hex);
            assertEquals(2, inverted.getCorrectedBitCount(), hex);

            for(int mask : MASKS)
            {
                if(mask != CSBK_MASK)
                {
                    CorrectedBinaryMessage other = CorrectedBinaryMessage.loadHex(hex);
                    assertEquals(2, CRCDMR.correctCCITT80(other, 0, 80, mask),
                        hex + " mask " + Integer.toHexString(mask));
                    assertEquals(hex, other.toHexString(), hex);
                }
            }
        }
    }

    @Test
    void everySingleBitErrorIsCorrected()
    {
        for(String hex : RECEIVED_CSBKS)
        {
            for(int x = 0; x < 96; x++)
            {
                CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
                message.flip(x);
                assertEquals(1, CRCDMR.correctCCITT80(message, 0, 80, CSBK_MASK), hex + " bit " + x);
                assertEquals(hex, message.toHexString(), hex + " bit " + x);
                assertEquals(1, message.getCorrectedBitCount(), hex + " bit " + x);
            }
        }
    }

    @Test
    void eachMaskPassesOnlyItsOwnDataType()
    {
        Random random = new Random(361);

        for(int transmitted : MASKS)
        {
            for(int x = 0; x < 20; x++)
            {
                CorrectedBinaryMessage message = message(random, transmitted);
                String hex = message.toHexString();

                for(int checked : MASKS)
                {
                    CorrectedBinaryMessage copy = CorrectedBinaryMessage.loadHex(hex);
                    int expected = transmitted == checked ? 0 : 2;
                    assertEquals(expected, CRCDMR.correctCCITT80(copy, 0, 80, checked),
                        hex + " sent " + Integer.toHexString(transmitted) + " checked " + Integer.toHexString(checked));
                    assertEquals(hex, copy.toHexString(), hex);
                }

                for(int bit = 0; bit < 96; bit += 7)
                {
                    CorrectedBinaryMessage error = CorrectedBinaryMessage.loadHex(hex);
                    error.flip(bit);
                    assertEquals(1, CRCDMR.correctCCITT80(error, 0, 80, transmitted), hex + " bit " + bit);
                    assertEquals(hex, error.toHexString(), hex + " bit " + bit);
                }
            }
        }
    }

    @Test
    void unmaskedOverload()
    {
        Random random = new Random(362);

        for(int x = 0; x < 20; x++)
        {
            CorrectedBinaryMessage message = message(random, 0);
            String hex = message.toHexString();

            BinaryMessage clean = BinaryMessage.loadHex(hex);
            CRCDMR.correctCCITT80(clean, 0, 80);
            assertEquals(CRC.PASSED, clean.getCRC(), hex);
            assertEquals(hex, clean.toHexString(), hex);

            BinaryMessage error = BinaryMessage.loadHex(hex);
            error.flip(85);
            CRCDMR.correctCCITT80(error, 0, 80);
            assertEquals(CRC.CORRECTED, error.getCRC(), hex);
            assertEquals(hex, error.toHexString(), hex);

            BinaryMessage inverted = BinaryMessage.loadHex(hex);
            inverted.load(80, 16, inverted.getInt(80, 95) ^ 0xFFFF);
            String invertedHex = inverted.toHexString();
            CRCDMR.correctCCITT80(inverted, 0, 80);
            assertEquals(CRC.FAILED_CRC, inverted.getCRC(), hex);
            assertEquals(invertedHex, inverted.toHexString(), hex);
        }
    }

    @Test
    void residualOfAnErrorFreeCSBKIsTheInvertedMask()
    {
        for(String hex : RECEIVED_CSBKS)
        {
            CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
            assertEquals(CSBK_MASK ^ 0xFFFF, CRCDMR.calculateResidual(message, 0, 80), hex);
            assertEquals(hex, message.toHexString(), hex);
        }
    }
}
