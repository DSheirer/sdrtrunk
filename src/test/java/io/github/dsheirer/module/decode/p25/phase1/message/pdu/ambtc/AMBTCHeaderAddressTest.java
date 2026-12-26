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

package io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.isp.AMBTCCallAlertRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.isp.AMBTCLocationRegistrationRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.isp.AMBTCRoamingAddressRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.isp.AMBTCStatusQueryRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.osp.AMBTCProtectionParameterBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.UnconfirmedDataBlock;
import org.junit.jupiter.api.Test;

/**
 * Extended format (MBT) messages carry the Source or Target Address in header octets 3-5 and the target or source ID
 * in data block 0 octets 2-4.  TIA-102.AABC-D Figures 6.1.4-2, 6.1.13-2, 6.1.18-2, 6.1.20-2 and 6.2.12-1.
 */
class AMBTCHeaderAddressTest
{
    //ISP header: source address FFFAB2, one block to follow, WACN (b19-b4) BEE0
    private static final String ISP_HEADER = "17FD00FFFAB281%02XBEE00000";
    //Block 0: WACN (b3-b0) 0, system 3A9, target or source ID 123456
    private static final String ID_BLOCK = "03A9123456";

    @Test
    void callAlertRequest()
    {
        AMBTCCallAlertRequest request = new AMBTCCallAlertRequest(
            sequence(String.format(ISP_HEADER, 0x1F), ID_BLOCK + "00000000000000"), 0x951, 1_000L);
        assertEquals(0xFFFAB2, request.getSourceAddress().getValue());
        assertEquals(0x123456, request.getTargetId().getValue());
        assertEquals(0xBEE00, request.getWacn().getValue());
        assertEquals(0x3A9, request.getSystem().getValue());
    }

    @Test
    void statusQueryRequest()
    {
        AMBTCStatusQueryRequest request = new AMBTCStatusQueryRequest(
            sequence(String.format(ISP_HEADER, 0x1A), ID_BLOCK + "00000000000000"), 0x951, 1_000L);
        assertEquals(0xFFFAB2, request.getSourceAddress().getValue());
        assertEquals(0x123456, request.getTargetId().getValue());
    }

    @Test
    void roamingAddressRequest()
    {
        AMBTCRoamingAddressRequest request = new AMBTCRoamingAddressRequest(
            sequence(String.format(ISP_HEADER, 0x36), ID_BLOCK + "00000000000000"), 0x951, 1_000L);
        assertEquals(0xFFFAB2, request.getSourceAddress().getValue());
        assertEquals(0x123456, request.getTargetId().getValue());
    }

    @Test
    void locationRegistrationRequest()
    {
        //Two blocks to follow; block 0 adds previous LRA 07 and group ABCD
        AMBTCLocationRegistrationRequest request = new AMBTCLocationRegistrationRequest(
            sequence("17FD00FFFAB2822DBEE00000", ID_BLOCK + "07ABCD000000000000", "000000000000000000000000"),
            0x951, 1_000L);
        assertEquals(0xFFFAB2, request.getSourceAddress().getValue());
        assertEquals(0x123456, request.getSourceId().getValue());
        assertEquals(0xABCD, request.getGroupAddress().getValue());
        assertEquals(0x07, request.getPreviousLra().getValue());
    }

    @Test
    void protectionParameterBroadcast()
    {
        //OSP header: target address FFFAB2, two blocks to follow, type 00, algorithm ID 84; block 0 starts with key ID 1234
        AMBTCProtectionParameterBroadcast broadcast = new AMBTCProtectionParameterBroadcast(
            sequence("37FD00FFFAB2823B00840000", "1234000000000000000000AA", "BBBBBBBBBBBBBBBB00000000"),
            0x951, 1_000L);
        assertEquals(0xFFFAB2, broadcast.getTargetAddress().getValue());
    }

    private static PDUSequence sequence(String header, String... blocks)
    {
        PDUSequence sequence = new PDUSequence(new AMBTCHeader(CorrectedBinaryMessage.loadHex(header), true),
            1_000L, 0x951);
        for(String block: blocks)
        {
            sequence.addDataBlock(new TestBlock(CorrectedBinaryMessage.loadHex(block)));
        }
        assertTrue(sequence.isComplete());
        return sequence;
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
