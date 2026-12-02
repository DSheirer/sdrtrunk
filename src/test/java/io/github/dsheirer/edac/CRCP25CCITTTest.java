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
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * P25 TSBK / PDU header CRC-CCITT check and single-bit correction (TIA-102.BAAA-B 5.2).
 */
public class CRCP25CCITTTest
{
    /**
     * TSBKs received from a P25 Phase 1 control channel that passed the CRC unchanged, one of each opcode with an
     * even and an odd number of set message bits.
     */
    private static final String[] RECEIVED_TSBKS = {
        "3C0000338D011B176C70F7BC", "3C0000338D011C17E47034A0", //Adjacent status broadcast
        "89900C8000000000000068C7", "09900DC000000000000016CC", //Motorola channel loading
        "3D001325E032091575621B36", "BD000322D0320A2510A28794", //Frequency band update
        "3300233840640A251584484B", "330033A580640915756275FC", //Frequency band update TDMA
        "0B90000000000000172C973D", "8B90000000000000172C7309", //Motorola base station ID
        "85904080C000000008005F47", "05904080C00000000800BB73", //Motorola traffic channel
        "3B0000BEE0038D172C7013A7", "BB0000BEE0038D172C70F793", //Network status broadcast
        "3A0000338D010D172C70B5F1", "BA0000338D010D172C7051C5", //RFSS status broadcast
        "96000040FFFFFFFF0001BBFF", "16000040FFFFFFFF00015FCB", //SNDCP data channel announcement
        "B900010D16440416800451A2", "3900010D16B004164404D956", //Secondary control channel broadcast
        "B00000042A337E0AA532F5D4", "B00000042A337E0AA4ECEC56"  //Synchronization broadcast
    };

    /**
     * TSBKs received from the same control channel with one bit error, the bit in error and the TSBK as it was
     * received elsewhere in the same recording without error.  Message bit errors and CRC bit errors, in messages with
     * an even and an odd number of set bits as received.
     */
    private static final Object[][] RECEIVED_SINGLE_BIT_ERRORS = {
        {"0B90000000000000172C7309", 0, "8B90000000000000172C7309"},
        {"330033A500640915756275FC", 32, "330033A580640915756275FC"},
        {"3900010D174404168004B596", 39, "3900010D164404168004B596"},
        {"BB0000BEE0038D172C74F793", 77, "BB0000BEE0038D172C70F793"},
        {"3C0000338D011A17F070D48E", 84, "3C0000338D011A17F070DC8E"},
        {"09900DC0000000000000164C", 88, "09900DC000000000000016CC"},
        {"BA0000338D010D172C7051D5", 91, "BA0000338D010D172C7051C5"},
        {"330033A580640915756275FD", 95, "330033A580640915756275FC"}
    };

    /**
     * Independent bitwise CRC-CCITT: remainder of M(x) * x^16 divided by x^16 + x^12 + x^5 + 1, no initial fill,
     * inverted (TIA-102.BAAA-B 5.2).
     */
    private static int crcCCITT(BinaryMessage message, int start, int length)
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

        return register ^ 0xFFFF;
    }

    private static int messageParity(BinaryMessage message)
    {
        return message.get(0, 80).cardinality() & 1;
    }

    @Test
    void receivedTSBKsMatchTheSpecificationCRC()
    {
        int[] parityCounts = new int[2];

        for(String hex : RECEIVED_TSBKS)
        {
            BinaryMessage message = BinaryMessage.loadHex(hex);
            assertEquals(96, message.size(), hex);
            assertEquals(crcCCITT(message, 0, 80), message.getInt(80, 95), "Transmitted CRC of " + hex);
            parityCounts[messageParity(message)]++;
        }

        assertEquals(11, parityCounts[0], "TSBKs with an even number of set message bits");
        assertEquals(11, parityCounts[1], "TSBKs with an odd number of set message bits");
    }

    @Test
    void checksumTableHoldsTheBitSyndromes()
    {
        assertEquals(96, CRCP25.CCITT_80_CHECKSUMS.length);
        int zeroMessageCRC = crcCCITT(new BinaryMessage(80), 0, 80);

        for(int x = 0; x < 80; x++)
        {
            BinaryMessage message = new BinaryMessage(80);
            message.set(x);
            assertEquals(crcCCITT(message, 0, 80) ^ zeroMessageCRC, CRCP25.CCITT_80_CHECKSUMS[x], "Message bit " + x);
        }

        for(int x = 80; x < 96; x++)
        {
            assertEquals(1 << (95 - x), CRCP25.CCITT_80_CHECKSUMS[x], "CRC bit " + x);
        }
    }

    @Test
    void receivedTSBKsPass()
    {
        for(String hex : RECEIVED_TSBKS)
        {
            CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
            assertEquals(0, CRCP25.correctCCITT80(message, 0, 80), hex);
            assertEquals(hex, message.toHexString(), hex);
            assertEquals(0, message.getCorrectedBitCount(), hex);

            BinaryMessage binaryMessage = BinaryMessage.loadHex(hex);
            CRCP25.correctCCITT80(binaryMessage, 0, 80);
            assertEquals(CRC.PASSED, binaryMessage.getCRC(), hex);
            assertEquals(hex, binaryMessage.toHexString(), hex);
        }
    }

    @Test
    void everySingleBitErrorIsCorrected()
    {
        for(String hex : RECEIVED_TSBKS)
        {
            for(int x = 0; x < 96; x++)
            {
                CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
                message.flip(x);
                assertEquals(1, CRCP25.correctCCITT80(message, 0, 80), hex + " bit " + x);
                assertEquals(hex, message.toHexString(), hex + " bit " + x);
                assertEquals(1, message.getCorrectedBitCount(), hex + " bit " + x);

                BinaryMessage binaryMessage = BinaryMessage.loadHex(hex);
                binaryMessage.flip(x);
                CRCP25.correctCCITT80(binaryMessage, 0, 80);
                assertEquals(CRC.CORRECTED, binaryMessage.getCRC(), hex + " bit " + x);
                assertEquals(hex, binaryMessage.toHexString(), hex + " bit " + x);
            }
        }
    }

    @Test
    void receivedSingleBitErrorsAreCorrected()
    {
        for(Object[] error : RECEIVED_SINGLE_BIT_ERRORS)
        {
            String received = (String)error[0];
            int bit = (Integer)error[1];
            String expected = (String)error[2];

            CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(received);
            CorrectedBinaryMessage difference = CorrectedBinaryMessage.loadHex(expected);
            difference.xor(message);
            assertEquals(1, difference.cardinality(), received);
            assertEquals(bit, difference.nextSetBit(0), received);

            assertEquals(1, CRCP25.correctCCITT80(message, 0, 80), received);
            assertEquals(expected, message.toHexString(), received);
            assertEquals(1, message.getCorrectedBitCount(), received);
        }
    }

    @Test
    void invertedCRCFails()
    {
        for(String hex : RECEIVED_TSBKS)
        {
            CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex(hex);
            message.load(80, 16, message.getInt(80, 95) ^ 0xFFFF);
            String inverted = message.toHexString();
            assertEquals(2, CRCP25.correctCCITT80(message, 0, 80), hex);
            assertEquals(inverted, message.toHexString(), hex);
            assertEquals(2, message.getCorrectedBitCount(), hex);

            BinaryMessage binaryMessage = BinaryMessage.loadHex(inverted);
            CRCP25.correctCCITT80(binaryMessage, 0, 80);
            assertEquals(CRC.FAILED_CRC, binaryMessage.getCRC(), hex);
            assertEquals(inverted, binaryMessage.toHexString(), hex);
        }
    }

    @Test
    void messageStartOffset()
    {
        String hex = RECEIVED_TSBKS[1];
        BinaryMessage tsbk = BinaryMessage.loadHex(hex);

        for(int x = 0; x < 96; x++)
        {
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(106);
            message.load(10, tsbk);
            message.flip(10 + x);
            assertEquals(1, CRCP25.correctCCITT80(message, 10, 90), "Bit " + x);
            assertEquals(hex, message.getSubMessage(10, 106).toHexString(), "Bit " + x);
            assertEquals(0, message.get(0, 10).cardinality(), "Bit " + x);
        }
    }
}
