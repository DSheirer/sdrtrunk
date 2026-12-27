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
package io.github.dsheirer.module.decode.tetra.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.analyze.OpcodeCount;
import io.github.dsheirer.module.analyze.OpcodeInventory;
import io.github.dsheirer.module.analyze.ProtocolDetails;
import io.github.dsheirer.module.decode.tetra.message.cmce.DAlert;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.util.List;
import org.junit.jupiter.api.Test;

public class TetraUnknownPduTest
{
    private static TetraContext context(int encryption)
    {
        return new TetraContext(1000, 1, 1, 1, TetraLogicalChannel.SCH_F, TetraAddress.NONE, encryption);
    }

    /**
     * TL-SDU of the protocol discriminator, then the PDU type, padded to the length
     */
    private static CorrectedBinaryMessage sdu(int discriminator, int type, int typeWidth, int length)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);
        message.load(0, 3, discriminator);
        message.load(3, typeWidth, type);
        return message;
    }

    /**
     * Test: a reserved CMCE PDU type is an unknown PDU that the inventory counts; a known type isn't; an encrypted one
     * isn't created
     */
    @Test
    void reservedCmcePduTypeIsUnknown()
    {
        TetraMessage message = TetraMessageFactory.createLayer3(sdu(2, 20, 5, 40), context(0), false);
        TetraUnknownPdu unknown = assertInstanceOf(TetraUnknownPdu.class, message);
        assertEquals(20, unknown.getPduType());
        assertTrue(unknown.getPduName().contains("CMCE D PDU TYPE 20"), unknown.getPduName());

        ProtocolDetails details = new ProtocolDetails(null);
        OpcodeInventory.tetra(unknown, details);
        List<OpcodeCount> opcodes = details.getOpcodes();
        assertEquals(1, opcodes.size());
        assertEquals("CMCE D 14", opcodes.get(0).getOpcodeLabel());

        assertInstanceOf(DAlert.class, TetraMessageFactory.createLayer3(sdu(2, 0, 5, 40), context(0), false));
        assertNull(TetraMessageFactory.createLayer3(sdu(2, 20, 5, 40), context(1), false));
    }

    /**
     * Test: a reserved protocol discriminator is an unknown PDU without a type; a PDU too short for its subtype isn't
     */
    @Test
    void reservedProtocolAndTruncatedPdus()
    {
        TetraUnknownPdu unknown = assertInstanceOf(TetraUnknownPdu.class,
            TetraMessageFactory.createLayer3(sdu(3, 0, 4, 40), context(0), false));
        assertEquals(-1, unknown.getPduType());
        ProtocolDetails details = new ProtocolDetails(null);
        OpcodeInventory.tetra(unknown, details);
        assertEquals("Protocol Discriminator 03", details.getOpcodes().get(0).getOpcodeLabel());

        //MM downlink type 12 needs its subtype
        assertNull(TetraMessageFactory.createLayer3(sdu(1, 12, 4, 10), context(0), false));
        //Reserved MM downlink type 13
        assertEquals(13, assertInstanceOf(TetraUnknownPdu.class,
            TetraMessageFactory.createLayer3(sdu(1, 13, 4, 20), context(0), false)).getPduType());
    }
}
