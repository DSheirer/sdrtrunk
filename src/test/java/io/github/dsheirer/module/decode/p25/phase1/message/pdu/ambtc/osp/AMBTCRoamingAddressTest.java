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
package io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.osp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25FullyQualifiedRadioIdentifier;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUMessageFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.UnconfirmedDataBlock;
import org.junit.jupiter.api.Test;

/**
 * Roaming address update (ROAM_ADDR_UPDT, OSP 0x37) and response (ROAM_ADDR_RSP, ISP 0x37), extended formats.
 * TIA-102.AABC-D Figures 6.2.26-1 to 6.2.26-3 and 6.1.21-2 to 6.1.21-4.  WACN A starts in header octet 9; each record
 * is a 20-bit WACN and 12-bit System ID packed across the data blocks.  The update carries the source ID in the last
 * data block; the response carries the SU address in the header.
 */
public class AMBTCRoamingAddressTest
{
    private static final int SOURCE = 0x765432;

    //Records A-H as {WACN, System}, each value distinct so that a misplaced field reads a different value
    private static final int[][] RECORDS = {{0x12345, 0x678}, {0x9ABCD, 0xEF0}, {0x13579, 0xBDF}, {0x2468A, 0xCE1},
            {0x0FEDC, 0xBA9}, {0x87654, 0x321}, {0x5A6B7, 0xC8D}, {0xE9F01, 0x234}};

    //Data block 0 of formats 2 and 3: A (low 12 bits), B, C, D (high 8 bits)
    private static final String BLOCK_A_TO_D = "3456789ABCDEF013579BDF24";
    //Data block 1 of format 3: D (low 12 bits), E, F, G (high 8 bits)
    private static final String BLOCK_D_TO_G = "68ACE10FEDCBA9876543215A";

    private static CorrectedBinaryMessage load(String hex)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(hex.length() * 4);
        for(int x = 0; x < hex.length(); x++)
        {
            int nibble = Character.digit(hex.charAt(x), 16);
            for(int bit = 0; bit < 4; bit++)
            {
                if((nibble & (0x8 >> bit)) != 0)
                {
                    message.set(x * 4 + bit);
                }
            }
        }
        return message;
    }

    /**
     * @param outbound true for ROAM_ADDR_UPDT (IO=1, address is the target), false for ROAM_ADDR_RSP (IO=0, address is
     * the source)
     */
    private static PDUSequence sequence(boolean outbound, String address, String... blocks)
    {
        return sequence(outbound, address, blocks.length, blocks);
    }

    private static PDUSequence sequence(boolean outbound, String address, int blocksToFollow, String... blocks)
    {
        //Unconfirmed MBT, SAP 0x3D, blocks to follow, opcode 0x37, LM=1 MSN=5, WACN A (b19-b12) 0x12
        String header = (outbound ? "37" : "17") + "FD00" + address + "8" + blocksToFollow + "3785120000";
        PDUSequence sequence = new PDUSequence(new AMBTCHeader(load(header), true), 0L, 0x3C0);
        for(String block: blocks)
        {
            sequence.addDataBlock(new TestBlock(load(block)));
        }
        return sequence;
    }

    private static void check(int record, APCO25FullyQualifiedRadioIdentifier address)
    {
        String label = "record " + (char)('A' + record);
        assertNotNull(address, label);
        assertEquals(RECORDS[record][0], address.getWacn(), label + " WACN");
        assertEquals(RECORDS[record][1], address.getSystem(), label + " system");
        assertEquals(SOURCE, address.getRadio(), label + " radio");
    }

    private static AMBTCRoamingAddressUpdate update(String... blocks)
    {
        return new AMBTCRoamingAddressUpdate(sequence(true, "123456", blocks), 0x3C0, 0L);
    }

    private static AMBTCRoamingAddressResponse response(String... blocks)
    {
        return new AMBTCRoamingAddressResponse(sequence(false, "765432", blocks), 0x3C0, 0L);
    }

    @Test
    void updateFormat1()
    {
        //A (low 12 bits), source ID, reserved, packet CRC
        AMBTCRoamingAddressUpdate update = update("345678765432000000000000");
        assertEquals(0x123456, update.getTargetAddress().getValue());
        check(0, update.getRoamingAddressA());
        assertNull(update.getRoamingAddressB());
        assertNull(update.getRoamingAddressC());
        assertNull(update.getRoamingAddressD());
        assertEquals(1, update.getIdentifiers().size());
    }

    @Test
    void updateFormat2()
    {
        AMBTCRoamingAddressUpdate update = update(BLOCK_A_TO_D, "68ACE1765432000000000000");
        check(0, update.getRoamingAddressA());
        check(1, update.getRoamingAddressB());
        check(2, update.getRoamingAddressC());
        check(3, update.getRoamingAddressD());
        assertNull(update.getRoamingAddressE());
        assertNull(update.getRoamingAddressF());
        assertNull(update.getRoamingAddressG());
        assertEquals(4, update.getIdentifiers().size());
    }

    @Test
    void updateFormat3()
    {
        AMBTCRoamingAddressUpdate update = update(BLOCK_A_TO_D, BLOCK_D_TO_G, "6B7C8D765432000000000000");
        check(0, update.getRoamingAddressA());
        check(1, update.getRoamingAddressB());
        check(2, update.getRoamingAddressC());
        check(3, update.getRoamingAddressD());
        check(4, update.getRoamingAddressE());
        check(5, update.getRoamingAddressF());
        check(6, update.getRoamingAddressG());
        assertEquals(7, update.getIdentifiers().size());
    }

    @Test
    void responseFormat1()
    {
        //A (low 12 bits), B, reserved, packet CRC
        AMBTCRoamingAddressResponse response = response("3456789ABCDEF00000000000");
        check(0, response.getRoamingAddressA());
        check(1, response.getRoamingAddressB());
        assertNull(response.getRoamingAddressC());
        assertEquals(2, response.getIdentifiers().size());
    }

    @Test
    void responseFormat2()
    {
        AMBTCRoamingAddressResponse response = response(BLOCK_A_TO_D, "68ACE10FEDCBA90000000000");
        check(0, response.getRoamingAddressA());
        check(1, response.getRoamingAddressB());
        check(2, response.getRoamingAddressC());
        check(3, response.getRoamingAddressD());
        check(4, response.getRoamingAddressE());
        assertNull(response.getRoamingAddressF());
        assertEquals(5, response.getIdentifiers().size());
    }

    @Test
    void responseFormat3()
    {
        AMBTCRoamingAddressResponse response = response(BLOCK_A_TO_D, BLOCK_D_TO_G, "6B7C8DE9F012340000000000");
        check(0, response.getRoamingAddressA());
        check(1, response.getRoamingAddressB());
        check(2, response.getRoamingAddressC());
        check(3, response.getRoamingAddressD());
        check(4, response.getRoamingAddressE());
        check(5, response.getRoamingAddressF());
        check(6, response.getRoamingAddressG());
        check(7, response.getRoamingAddressH());
        assertEquals(8, response.getIdentifiers().size());
    }

    @Test
    void updateMissingLastBlock()
    {
        //Format 2 with only data block 0 received: the source ID is in the missing block, so nothing is decoded
        AMBTCRoamingAddressUpdate update = new AMBTCRoamingAddressUpdate(sequence(true, "123456", 2, BLOCK_A_TO_D),
                0x3C0, 0L);
        assertNull(update.getRoamingAddressA());
        assertEquals(0, update.getIdentifiers().size());
    }

    @Test
    void responseMissingLastBlock()
    {
        //Format 3 with data blocks 0 and 1 received: A to F are complete, G and H are not
        AMBTCRoamingAddressResponse response = new AMBTCRoamingAddressResponse(sequence(false, "765432", 3,
                BLOCK_A_TO_D, BLOCK_D_TO_G), 0x3C0, 0L);
        check(5, response.getRoamingAddressF());
        assertNull(response.getRoamingAddressG());
        assertNull(response.getRoamingAddressH());
        assertEquals(6, response.getIdentifiers().size());
    }

    @Test
    void lastMessageAndSequence()
    {
        AMBTCRoamingAddressUpdate update = update("345678765432000000000000");
        assertTrue(update.isLastMessage());
        assertTrue(update.toString().contains("MSN:5 (FINAL)"), update.toString());
        assertTrue(update.toString().contains(" TO:"), update.toString());
    }

    @Test
    void factory()
    {
        assertInstanceOf(AMBTCRoamingAddressUpdate.class,
                PDUMessageFactory.createAMBTC(sequence(true, "123456", "345678765432000000000000"), 0x3C0, 0L));
        assertInstanceOf(AMBTCRoamingAddressResponse.class,
                PDUMessageFactory.createAMBTC(sequence(false, "765432", "3456789ABCDEF00000000000"), 0x3C0, 0L));
    }

    private static class TestBlock extends UnconfirmedDataBlock
    {
        private final CorrectedBinaryMessage mMessage;

        private TestBlock(CorrectedBinaryMessage message)
        {
            super(new float[98]);
            mMessage = message;
        }

        @Override
        public CorrectedBinaryMessage getMessage()
        {
            return mMessage;
        }
    }
}
