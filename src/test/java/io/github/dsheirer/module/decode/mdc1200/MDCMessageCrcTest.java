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

package io.github.dsheirer.module.decode.mdc1200;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.junit.jupiter.api.Test;

/**
 * Tests the MDC-1200 packet CRC check and convolutional error correction against an over-the-air PTT ID packet.
 */
public class MDCMessageCrcTest
{
    /**
     * De-interleaved first packet of an over-the-air PTT ID (pre) burst from unit 0911: 56 data bits (opcode 01,
     * argument 00, unit 09 11, CRC 54 35, status 00, each byte LSB first) followed by 56 parity bits.  The parity
     * contains one bit error, as received.
     */
    private static final String PACKET = "1000000000000000100100001000100000101010101011000000000010100111" +
        "000000001011001001101100010000011111100011010000";
    private static final int PACKET_OFFSET = 40;
    private static final int MESSAGE_LENGTH = 304;
    private static final int UNIT_0911 = 0x0911;

    private static CorrectedBinaryMessage message(int... flippedPacketBits)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(MESSAGE_LENGTH);

        for(int x = 0; x < PACKET.length(); x++)
        {
            if(PACKET.charAt(x) == '1')
            {
                message.set(PACKET_OFFSET + x);
            }
        }

        for(int bit : flippedPacketBits)
        {
            message.flip(PACKET_OFFSET + bit);
        }

        return message;
    }

    @Test
    void receivedPacketPassesCrc()
    {
        MDCMessage mdc = new MDCMessage(message());
        assertTrue(mdc.isValid());
        assertEquals(UNIT_0911, mdc.getFromIdentifier().getValue());
        assertEquals(0x01, mdc.getOpcode());
    }

    @Test
    void parityBitErrorPassesCrcWithoutCorrection()
    {
        CorrectedBinaryMessage message = message(60);
        assertTrue(new MDCMessage(message).isValid());
        assertEquals(0, message.getCorrectedBitCount());
    }

    @Test
    void dataBitErrorsAreCorrected()
    {
        for(int[] flips : new int[][]{{3}, {20}, {3, 20}, {3, 20, 33}})
        {
            CorrectedBinaryMessage message = message(flips);
            MDCMessage mdc = new MDCMessage(message);
            assertTrue(mdc.isValid(), "Correct " + flips.length + " bit error(s)");
            assertEquals(UNIT_0911, mdc.getFromIdentifier().getValue());
            assertEquals(flips.length, message.getCorrectedBitCount());
        }
    }

    @Test
    void unitIdIsCorrectedBeforeItIsRead()
    {
        //Bit 20 is in the unit ID high byte.  The unit ID is read before isValid() is called.
        MDCMessage mdc = new MDCMessage(message(20));
        assertEquals(UNIT_0911, mdc.getFromIdentifier().getValue());
        assertTrue(mdc.isValid());
    }

    @Test
    void uncorrectablePacketFailsCrc()
    {
        int[] flips = new int[14];

        for(int x = 0; x < flips.length; x++)
        {
            flips[x] = x * 4;
        }

        assertFalse(new MDCMessage(message(flips)).isValid());
    }
}
