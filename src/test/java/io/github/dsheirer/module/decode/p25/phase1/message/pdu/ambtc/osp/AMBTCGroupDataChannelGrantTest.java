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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.UnconfirmedDataBlock;
import org.junit.jupiter.api.Test;

/**
 * Group data channel grant (GRP_DATA_CH_GRANT, opcode 0x11), extended format.  TIA-102.AABC-D Figure 5.2.2-2 puts
 * Channel (T) in data block octets 0-1, Channel (R) in octets 2-3 and the Group Address in octets 4-5, followed by two
 * reserved octets.  That differs from the group voice grant (Figure 4.2.1-2), which starts with two reserved octets.
 */
public class AMBTCGroupDataChannelGrantTest
{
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

    private static AMBTCGroupDataChannelGrant grant(String block)
    {
        //Header: unconfirmed MBT, SAP 0x3D, source address 0x000001, one block to follow, opcode 0x11
        PDUSequence sequence = new PDUSequence(new AMBTCHeader(load("37FD00000001811100000000"), true), 0L, 0x3C0);
        sequence.addDataBlock(new TestBlock(load(block)));
        return new AMBTCGroupDataChannelGrant(sequence, 0x3C0, 0L);
    }

    @Test
    void explicitChannel()
    {
        //Channel (T) 1-0x123, Channel (R) 2-0x456, group 0xABCD, reserved
        AMBTCGroupDataChannelGrant grant = grant("11232456ABCD000000000000");
        assertEquals(0xABCD, grant.getGroupAddress().getValue());
        assertTrue(grant.isExtendedChannel());
        APCO25Channel channel = grant.getChannel();
        assertEquals(1, channel.getValue().getDownlinkBandIdentifier());
        assertEquals(0x123, channel.getValue().getDownlinkChannelNumber());
        assertEquals(2, channel.getValue().getUplinkBandIdentifier());
        assertEquals(0x456, channel.getValue().getUplinkChannelNumber());
    }

    @Test
    void sameChannel()
    {
        //Channel (T) = Channel (R) = 1-0x123, group 0x0042
        AMBTCGroupDataChannelGrant grant = grant("112311230042000000000000");
        assertEquals(0x0042, grant.getGroupAddress().getValue());
        assertFalse(grant.isExtendedChannel());
        assertEquals(1, grant.getChannel().getValue().getDownlinkBandIdentifier());
        assertEquals(0x123, grant.getChannel().getValue().getDownlinkChannelNumber());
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
