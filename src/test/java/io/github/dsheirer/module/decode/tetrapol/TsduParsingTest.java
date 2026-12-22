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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.GroupListTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.LayoutTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.NeighbouringCell;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Tsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduFactory;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduLayouts;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduType;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.UnknownTsdu;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decoding of TSDUs from octets built to the formats of PAS 0001-3-2 4.4.
 */
public class TsduParsingTest
{
    private static Tsdu create(int... octets)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(octets.length * 8);

        for(int x = 0; x < octets.length * 8; x++)
        {
            if(((octets[x / 8] >> (7 - x % 8)) & 1) == 1)
            {
                message.set(x);
            }
        }

        return TsduFactory.create(message, 0, 0, TetrapolLogicalChannel.SDCH);
    }

    private static void assertContains(Tsdu tsdu, String... expected)
    {
        String text = tsdu.toString();

        for(String value : expected)
        {
            assertTrue(text.contains(value), "Expected [" + value + "] in: " + text);
        }
    }

    /**
     * Every TSDU type with a CODOP has a decoder.
     */
    @Test
    public void everyTypeHasDecoder()
    {
        for(TsduType type : TsduType.values())
        {
            if(type != TsduType.UNKNOWN)
            {
                Tsdu tsdu = create(type.getCodop(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
                assertFalse(tsdu instanceof UnknownTsdu, "No decoder for " + type);
                tsdu.toString();
            }
        }
    }

    /**
     * Packed 4 and 12-bit fields, a cell identifier and the optional TTI.
     */
    @Test
    public void emergencyChannelActivation()
    {
        Tsdu tsdu = create(0x56, 0x91, 0x23, 0x04, 0x59, 0xB0, 0x68, 0x67, 0x00, 0x05, 0x2A, 0xBC);
        assertInstanceOf(LayoutTsdu.class, tsdu);
        assertContains(tsdu, "GROUP:291", "CELL:RSW:5 BS:4", "CHANNEL:2480", "SCR UP:104", "SCR DOWN:103", "KEY:CLEAR",
            "TTI:2.ABC");
        assertEquals(2480, ((LayoutTsdu)tsdu).getValue("CHANNEL"));
    }

    /**
     * A 1-bit and a 27-bit field followed by a 12-bit field fill 5 octets without unused bits.
     */
    @Test
    public void objectCallActivation()
    {
        Tsdu tsdu = create(0x86, 0x8B, 0xC6, 0x14, 0xE9, 0xB0, 0x0F, 0x10, 0x00);
        assertContains(tsdu, "OC MODE:1", "OBJECT:12345678", "CHANNEL:2480", "SCR UP:15", "SCR DOWN:16");
    }

    /**
     * The 9-digit RT identifier follows the cell identifier.
     */
    @Test
    public void dataDownlinkStatus()
    {
        Tsdu tsdu = create(0x4E, 0x12, 0x34, 0x04, 0x51, 0x23, 0x45, 0x67, 0x89);
        assertContains(tsdu, "RT STATUS CODE:12", "RT STATUS INFO:34", "CELL:RSW:5 BS:4", "RT:123456789");
    }

    /**
     * Optional address (TV) and additional setup parameter elements.
     */
    @Test
    public void callWaitingOptionalElements()
    {
        Tsdu tsdu = create(0x12, 0x21, 0x07, 0x06, 0x11, 0x23, 0x45, 0x67, 0x89, 0x84, 0x01);
        assertContains(tsdu, "CALL PRIORITY:2", "APPLI SAP:1", "CALL ID:7", "ADDRESS:123-4-56-789",
            "ADD SETUP PARAM:01");
    }

    /**
     * Repeated group identifiers following a count.
     */
    @Test
    public void openChannelSetup()
    {
        Tsdu tsdu = create(0x51, 0x05, 0x00, 0x21, 0x23, 0x45, 0x60);
        assertContains(tsdu, "COVERAGE:5", "OG NB:2", "GROUP:291", "GROUP:1110");
    }

    /**
     * Open channel, talk-group and emergency sections of the group list.
     */
    @Test
    public void groupList()
    {
        Tsdu tsdu = create(0x92, 0x23, 0x81, 0xC1, 0x05, 0x31, 0x23, 0x20, 0x05, 0x41, 0x07, 0x00, 0x10, 0x01, 0x81,
            0x04, 0x50, 0x00);
        assertInstanceOf(GroupListTsdu.class, tsdu);
        assertEquals(3, ((GroupListTsdu)tsdu).getEntries().size());
        assertContains(tsdu, "REVISION:1", "COVERED CELL", "WAKE UP:BITMAP INDEX:1",
            "[OPEN CHANNEL COVERAGE:5 PRIORITY:3 GROUP:291 ADDITIONAL PARTICIPANTS NEIGHBOURS:1,3]",
            "[TALKGROUP COVERAGE:7 MULTI-BN NEIGHBOURS:1]", "[EMERGENCY CELL:RSW:5 BS:4]");
    }

    /**
     * Priority talk-groups with their coverage.
     */
    @Test
    public void talkgroupPriorityList()
    {
        Tsdu tsdu = create(0x98, 0x40, 0x80, 0x02, 0x01, 0x23, 0x05, 0x04, 0x56, 0x06);
        assertContains(tsdu, "REVISION:2", "TALKGROUPS:2", "[TALKGROUP GROUP:291 COVERAGE:5]",
            "[TALKGROUP GROUP:1110 COVERAGE:6]");
    }

    /**
     * Master base network of each group communication.
     */
    @Test
    public void groupMaster()
    {
        Tsdu tsdu = create(0x99, 0x30, 0xC1, 0x05, 0x1A, 0x00, 0x02, 0x00);
        assertContains(tsdu, "UMBRELLA CELL", "[OPEN CHANNEL COVERAGE:5 MASTER BN:26 MASTER BN NB:2]");
    }

    /**
     * Operational groups in the T_L_V_i list.
     */
    @Test
    public void informationDelivery()
    {
        Tsdu tsdu = create(0xC5, 0x01, 0x03, 0x12, 0x34, 0x56, 0x03, 0x00);
        assertContains(tsdu, "NETWORK OG:291", "NETWORK OG:1110");
    }

    /**
     * The optional cell identifier and adjacent base network lists of the neighbouring cells.
     */
    @Test
    public void neighbouringCellOptionalLists()
    {
        Tsdu tsdu = create(0x94, 0x02, 0x00, 0x18, 0xC5, 0x03, 0x08, 0xC7, 0x83, 0x02, 0x03, 0x04, 0x50, 0x46,
            0x04, 0x02, 0x12, 0x30);
        NeighbouringCell cell = assertInstanceOf(NeighbouringCell.class, tsdu);
        assertEquals("RSW:5 BS:4", cell.getCellId(0));
        assertEquals("RSW:6 BS:4", cell.getCellId(1));
        assertEquals("123", cell.getBaseNetworkDescription(0, 26));
        assertEquals("SAME (26)", cell.getBaseNetworkDescription(1, 26));
        assertContains(tsdu, "[CHANNEL:2245 CELL:RSW:5 BS:4 BN:123");
    }

    /**
     * Layouts don't replace the dedicated decoders.
     */
    @Test
    public void dedicatedDecodersKept()
    {
        assertEquals(null, TsduLayouts.get(TsduType.D_SYSTEM_INFO));
        assertEquals(null, TsduLayouts.get(TsduType.D_GROUP_ACTIVATION));
    }
}
