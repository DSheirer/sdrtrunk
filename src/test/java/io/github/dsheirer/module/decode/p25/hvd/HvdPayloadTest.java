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

package io.github.dsheirer.module.decode.p25.hvd;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Slots received from three sites of a system, with content that matches the first site's P25 Phase 1 control channel */
class HvdPayloadTest
{
    private static final String IDLE = "1E808C7D9A5A40605C00000000000000000000000000301A48084EA7E5DB235ED41CA";
    private static final String IDLE_SITE_2 = "1E808C7D8707006C5C000000000000000000000000003007080D28496F467E0B16DD0";

    @Test
    void decodesIdle()
    {
        HvdMessage message = message(IDLE);
        assertTrue(message.isValid());
        HvdPayload payload = message.getPayload();
        assertEquals("7A0231F6696901817000000000000000000000000003", payload.getHex());
        assertEquals(HvdPayload.Type.IDLE, payload.getType());
        assertEquals(0, payload.getMessageNumber());
        assertNull(payload.getRadio());
        assertEquals(0, payload.getCorrectedBitCount());
        assertEquals(0x069, payload.getNAC().getValue());
        assertEquals(0x1F6, payload.getRfssStatus().getSystem().getValue());
        assertEquals(0x69, payload.getRfssStatus().getRFSS().getValue());
        assertEquals(0x69, payload.getRfssStatus().getSite().getValue());
        assertEquals(0x02, payload.getRfssStatus().getLRA().getValue());
        assertEquals("0-385", payload.getRfssStatus().getChannel().toString());
        assertEquals(6, message.getIdentifiers().size());
        assertEquals(0x01C, message(IDLE_SITE_2).getPayload().getNAC().getValue());
    }

    @Test
    void decodesOtherMessages()
    {
        String[][] slots = {
            {"000000002563D1F10000000000000000000000000000001A4C4B222A4B3D6548C63B8",
                "00000000958F47C40000000000000000000000000000", "ACCESS", "68"},
            {"1E808C7D9A5A40605C00000000000000000000000000301A444989900AD1D89BE6774",
                "7A0231F6696901817000000000000000000000000003", "IDLE", "68"},
            {"2563D1C83FFFFFFFFFFFFFF3FFF00000000000000000101A4808C93714870AE28B0B1",
                "958F4720FFFFFFFFFFFFFFFFFF000000000000000001", "ACKNOWLEDGE", "0"},
            {"20A92563D1C000000000000000000000000000000000301A48040F0337808E784F281",
                "82A4958F470000000000000000000000000000000003", "RELEASE", "0"}};

        for(String[] slot: slots)
        {
            HvdPayload payload = message(slot[0]).getPayload();
            assertEquals(slot[1], payload.getHex());
            assertEquals(HvdPayload.Type.valueOf(slot[2]), payload.getType());
            assertEquals(Integer.parseInt(slot[3]), payload.getMessageNumber());
            assertEquals(payload.getType() == HvdPayload.Type.IDLE ? null : 9801543,
                payload.getRadio() == null ? null : payload.getRadio().getValue());
            assertFalse(payload.isPage());
            assertEquals(0, payload.getCorrectedBitCount());
            assertEquals(0x069, payload.getNAC().getValue());
        }
    }

    @Test
    void correctsUpToTheSymbolLimit()
    {
        //Interference that was received in the middle of an idle slot
        HvdPayload received = message("1E808C7D9A5A40605C00000000000000000000000000301A48084EA7E5DB281ED41CA").getPayload();
        assertEquals(message(IDLE).getPayload().getHex(), received.getHex());
        assertEquals(4, received.getCorrectedBitCount());

        for(int errors = 1; errors <= 7; errors++)
        {
            char[] hex = IDLE.toCharArray();

            //Hex digits that are 6 apart are always in different 6-bit symbols
            for(int x = 0; x < errors; x++)
            {
                hex[4 + 6 * x] = Character.forDigit(Character.digit(hex[4 + 6 * x], 16) ^ 1, 16);
            }

            HvdMessage message = message(new String(hex).toUpperCase());

            if(errors <= HvdPayload.MAX_CORRECTED_SYMBOLS)
            {
                assertEquals(message(IDLE).getPayload().getHex(), message.getPayload().getHex());
                assertEquals(errors, message.getPayload().getCorrectedBitCount());
            }
            else
            {
                assertNull(message.getPayload());
                assertFalse(message.isValid());
                assertTrue(message.getIdentifiers().isEmpty());
            }
        }
    }

    @Test
    void rejectsRandomSlots()
    {
        Random random = new Random(1);

        for(int x = 0; x < 20000; x++)
        {
            assertNull(HvdPayload.decode(HvdTestSignal.randomHex(69, random), 1));
        }
    }

    private static HvdMessage message(String hex)
    {
        return new HvdMessage(0, 1, hex, 0);
    }
}
