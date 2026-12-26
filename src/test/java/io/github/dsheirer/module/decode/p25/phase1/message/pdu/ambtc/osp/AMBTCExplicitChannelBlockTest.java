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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.UnconfirmedDataBlock;
import org.junit.jupiter.api.Test;

/**
 * Explicit-channel detection for the two-block MBT grants (UU_V_CH_GRANT_EXP 0x04, UU_V_CH_GRANT_UPDT_EXP 0x06 and
 * the individual data channel grant 0x10).  TIA-102.AABC-E puts Channel (T) in the first data block (octets 10-11)
 * and Channel (R) in the last data block (octets 0-1).
 *
 * Case A: Channel (T) = 0-0x123, Channel (R) = 0-0x124, and first-block bits 4-15 (source WACN/system) happen to be
 * 0x123.  The channels differ, so the grant is explicit.
 * Case B: Channel (T) = Channel (R) = 0-0x123, source WACN BEE00 / system 860.  The channels are the same, so it is not.
 */
public class AMBTCExplicitChannelBlockTest
{
    private static final String BLOCK_0_A = "012345670000640000C80123";
    private static final String BLOCK_1_A = "012400000000000000000000";
    private static final String BLOCK_0_B = "BEE008600000640000C80123";
    private static final String BLOCK_1_B = "012300000000000000000000";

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

    private static PDUSequence sequence(int opcode, String block0, String block1)
    {
        String header = String.format("37FD0000010282%02X00BE0000", opcode);
        PDUSequence sequence = new PDUSequence(new AMBTCHeader(load(header), true), 0L, 0x3C0);
        sequence.addDataBlock(new TestBlock(load(block0)));
        sequence.addDataBlock(new TestBlock(load(block1)));
        return sequence;
    }

    @Test
    void unitToUnitGrant()
    {
        assertTrue(new AMBTCUnitToUnitVoiceServiceChannelGrant(sequence(4, BLOCK_0_A, BLOCK_1_A), 0x3C0, 0L).isExtendedChannel());
        assertFalse(new AMBTCUnitToUnitVoiceServiceChannelGrant(sequence(4, BLOCK_0_B, BLOCK_1_B), 0x3C0, 0L).isExtendedChannel());
    }

    @Test
    void unitToUnitGrantUpdate()
    {
        assertTrue(new AMBTCUnitToUnitVoiceServiceChannelGrantUpdate(sequence(6, BLOCK_0_A, BLOCK_1_A), 0x3C0, 0L).isExtendedChannel());
        assertFalse(new AMBTCUnitToUnitVoiceServiceChannelGrantUpdate(sequence(6, BLOCK_0_B, BLOCK_1_B), 0x3C0, 0L).isExtendedChannel());
    }

    @Test
    void individualDataChannelGrant()
    {
        assertTrue(new AMBTCIndividualDataChannelGrant(sequence(0x10, BLOCK_0_A, BLOCK_1_A), 0x3C0, 0L).isExtendedChannel());
        assertFalse(new AMBTCIndividualDataChannelGrant(sequence(0x10, BLOCK_0_B, BLOCK_1_B), 0x3C0, 0L).isExtendedChannel());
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
