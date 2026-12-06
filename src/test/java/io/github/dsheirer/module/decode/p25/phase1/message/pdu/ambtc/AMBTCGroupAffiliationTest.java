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
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25FullyQualifiedTalkgroupIdentifier;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.isp.AMBTCGroupAffiliationRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.osp.AMBTCGroupAffiliationResponse;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.UnconfirmedDataBlock;
import io.github.dsheirer.module.decode.p25.reference.Response;
import org.junit.jupiter.api.Test;

/**
 * Group affiliation extended format (MBT) field layouts per TIA-102.AABC-E.
 */
class AMBTCGroupAffiliationTest
{
    @Test
    void responseDecodesTheFullGroupWacnAndASixteenBitGroupId()
    {
        //CRC-valid outbound Group Affiliation Response - Extended Format from an off-air capture
        AMBTCGroupAffiliationResponse response = new AMBTCGroupAffiliationResponse(
            sequence("37FD00FFFAB28228BEE003AD", "03A93715FFA6FFC200000000", "00000000000000009FE2724E"),
            0x951, 1_000L);

        APCO25FullyQualifiedTalkgroupIdentifier group = response.getGroupAddress();
        assertEquals(0xBEE00, group.getWacn());     //header octets 8-9 plus block 0 octet 0 high nibble
        assertEquals(0x3A9, group.getSystem());
        assertEquals(0x3715, group.getTalkgroup()); //block 0 octets 2-3 only
        assertEquals(0xFFC2, group.getValue());     //working group address, block 0 octets 6-7
        assertEquals(0xFFA6, response.getAnnouncementGroup().getValue());
        assertEquals(0xFFFAB2, response.getTargetAddress().getValue());
        assertEquals(Response.ACCEPTED, response.getAffiliationResponse());
    }

    @Test
    void requestReadsTheSourceFromTheHeaderAndTheGroupFromTheDataBlock()
    {
        //Inbound Group Affiliation Request - Extended Format: source FFFAB2 in header octets 3-5; WACN BEE00,
        //System 3A9 and Group 3715 split between the header and the data block.
        AMBTCGroupAffiliationRequest request = new AMBTCGroupAffiliationRequest(
            sequence("17FD00FFFAB28128BEE00000", "03A937158000000000000000"), 0x951, 1_000L);

        assertEquals(0xFFFAB2, request.getSourceAddress().getValue());
        assertEquals(0x3715, request.getGroupId().getValue());
        assertEquals(0xBEE00, request.getWacn().getValue());
        assertEquals(0x3A9, request.getSystem().getValue());
    }

    private static PDUSequence sequence(String header, String... blocks)
    {
        PDUSequence sequence = new PDUSequence(new AMBTCHeader(CorrectedBinaryMessage.loadHex(header), true),
            1_000L, 0x951);
        for(String block: blocks)
        {
            sequence.addDataBlock(new DecodedDataBlock(CorrectedBinaryMessage.loadHex(block)));
        }
        assertTrue(sequence.isComplete());
        return sequence;
    }

    /**
     * Unconfirmed data block holding an already-decoded 96-bit payload.
     */
    private static class DecodedDataBlock extends UnconfirmedDataBlock
    {
        private final CorrectedBinaryMessage mMessage;

        private DecodedDataBlock(CorrectedBinaryMessage message)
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
