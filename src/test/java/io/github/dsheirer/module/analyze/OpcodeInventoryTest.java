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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWordFactory;
import java.util.List;
import org.junit.jupiter.api.Test;

public class OpcodeInventoryTest
{
    private static LinkControlWord lcw(int... octets)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);

        for(int x = 0; x < octets.length; x++)
        {
            message.load(x * 8, 8, octets[x]);
        }

        LinkControlWord lcw = LinkControlWordFactory.create(message, 0, false);
        lcw.setValid(true);
        return lcw;
    }

    /**
     * Test: a link control with a vendor ID is counted, known or not; a known standard one isn't; an unknown standard
     * one is counted as Standard
     */
    @Test
    void countsVendorAndUnknownStandardLinkControl()
    {
        ProtocolDetails details = new ProtocolDetails(null);
        //Standard group voice channel user (LCO 0, SF set): known, not counted
        OpcodeInventory.linkControl(lcw(0x40, 0x00), details);
        //Motorola (0x90) LCO 0x0F, twice
        OpcodeInventory.linkControl(lcw(0x0F, 0x90), details);
        OpcodeInventory.linkControl(lcw(0x0F, 0x90), details);
        //Standard LCO 0x3E: not a standard opcode
        OpcodeInventory.linkControl(lcw(0x40 | 0x3E, 0x00), details);
        //Invalid: not counted
        LinkControlWord invalid = lcw(0x0F, 0x90);
        invalid.setValid(false);
        OpcodeInventory.linkControl(invalid, details);

        List<OpcodeCount> opcodes = details.getOpcodes();
        assertEquals(2, opcodes.size(), opcodes.toString());
        OpcodeCount motorola = opcodes.get(0);
        assertEquals("LC", motorola.message());
        assertEquals(0x90, motorola.vendorId());
        assertEquals(0x0F, motorola.opcode());
        assertEquals(2, motorola.count());
        assertTrue(motorola.getVendorLabel().endsWith("(90)"), motorola.getVendorLabel());
        assertEquals("LC 0F", motorola.getOpcodeLabel());
        OpcodeCount standard = opcodes.get(1);
        assertEquals(OpcodeCount.STANDARD, standard.vendor());
        assertEquals(0x3E, standard.opcode());
        assertEquals(OpcodeCount.UNKNOWN, standard.name());
        assertEquals(1, standard.count());
    }

    /**
     * Test: merging adds the counts of the same opcode and keeps the others, largest count first
     */
    @Test
    void mergeAddsCounts()
    {
        OpcodeCount a = new OpcodeCount("TSBK OSP", "MOTOROLA", 0x90, 0x05, "MOTOROLA_OSP_X", 3);
        OpcodeCount b = new OpcodeCount("TSBK OSP", "MOTOROLA", 0x90, 0x06, OpcodeCount.UNKNOWN, 2);
        List<OpcodeCount> merged = OpcodeCount.merge(List.of(a, b), List.of(b.withCount(5)));
        assertEquals(2, merged.size());
        assertEquals(0x06, merged.get(0).opcode());
        assertEquals(7, merged.get(0).count());
        assertEquals(3, merged.get(1).count());
        assertEquals(List.of(a), OpcodeCount.merge(null, List.of(a)));
    }
}
