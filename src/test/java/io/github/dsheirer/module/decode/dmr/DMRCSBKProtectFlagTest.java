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
package io.github.dsheirer.module.decode.dmr;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCDMR;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessageFactory;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.Opcode;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.ProtectedCSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.hytera.HyteraXPTAdjacentSites;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.hytera.HyteraXPTSiteState;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.PrivateVoiceChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.TalkgroupVoiceChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.data.header.MBCHeader;
import io.github.dsheirer.module.decode.dmr.message.data.mbc.MBCContinuationBlock;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The CSBK Protect Flag (PF, TS 102 361-1 9.1.8 / Table 9.9 and 9.3.10 / Table 9.25) is reserved and set to 0.  A CSBK
 * with PF set is protected: it isn't parsed or acted on, and it isn't an encrypted call.
 */
public class DMRCSBKProtectFlagTest
{
    private static final int CSBK_CRC_MASK = 0xA5A5;
    private static final int MBC_HEADER_CRC_MASK = 0xAAAA;
    private static final int MBC_LAST_BLOCK_CRC_MASK = 0x0;
    private static final int DATA_TYPE_CSBK = 3;
    private static final int DATA_TYPE_MBC_HEADER = 4;
    private static final int DATA_TYPE_MBC_BLOCK = 5;
    private static final int OPCODE_PRIVATE_VOICE_GRANT = 48;
    private static final int OPCODE_TALKGROUP_VOICE_GRANT = 49;
    private static final int OPCODE_HYTERA_XPT_SITE_STATE = 10;
    private static final int OPCODE_HYTERA_XPT_ADJACENT_SITES = 11;
    private static final int FID_HYTERA_68 = 0x68;
    private static final int LOGICAL_CHANNEL = 5;
    private static final int TARGET = 1234;
    private static final int SOURCE = 5678;

    /**
     * Fills bits 80 to 95 with the CRC of bits 0 to 79 under the mask.
     */
    private static void setCRC(CorrectedBinaryMessage message, int mask)
    {
        int crc = mask ^ 0xFFFF;

        for(int i = message.nextSetBit(0); i >= 0 && i < 80; i = message.nextSetBit(i + 1))
        {
            crc ^= CRCDMR.CCITT_80_CHECKSUMS[i];
        }

        message.load(80, 16, crc);
    }

    /**
     * Slot type with the data type, at the 4 bit offset SlotType uses.
     */
    private static SlotType slotType(int dataType)
    {
        CorrectedBinaryMessage slotTypeBits = new CorrectedBinaryMessage(24);
        slotTypeBits.load(8, 4, dataType);
        return new SlotType(slotTypeBits);
    }

    /**
     * Voice channel grant bits (TS 102 361-4 tables 7.12 and 7.11): LB, PF, opcode, FID = 0, LPCN, LCN = 0 (timeslot
     * 1), target and source, with a valid CRC under the mask.
     */
    private static CorrectedBinaryMessage grantBits(int opcode, boolean lastBlock, boolean protectFlag, int mask)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);

        if(lastBlock)
        {
            message.set(0);
        }

        if(protectFlag)
        {
            message.set(1);
        }

        message.load(2, 6, opcode);
        message.load(8, 8, 0);
        message.load(16, 12, LOGICAL_CHANNEL);
        message.load(32, 24, TARGET);
        message.load(56, 24, SOURCE);
        setCRC(message, mask);
        return message;
    }

    private static CSBKMessage create(CorrectedBinaryMessage message)
    {
        return CSBKMessageFactory.create(null, message, null, slotType(DATA_TYPE_CSBK), 1000L, 1);
    }

    /**
     * Creates a single block voice channel grant CSBK with a valid CRC.
     */
    private static CSBKMessage grant(int opcode, boolean protectFlag)
    {
        CSBKMessage csbk = create(grantBits(opcode, true, protectFlag, CSBK_CRC_MASK));
        assertTrue(csbk.isValid(), "test grant has a valid CRC");
        return csbk;
    }

    /**
     * Talkgroup voice channel grant multi-block CSBK header bits with a valid CRC.
     */
    private static CorrectedBinaryMessage headerBits(boolean protectFlag)
    {
        return grantBits(OPCODE_TALKGROUP_VOICE_GRANT, false, protectFlag, MBC_HEADER_CRC_MASK);
    }

    /**
     * Creates a two block CSBK from the header bits and a last block with a valid CRC.
     */
    private static CSBKMessage multiBlock(CorrectedBinaryMessage headerBits)
    {
        MBCHeader header = new MBCHeader(null, headerBits, null, slotType(DATA_TYPE_MBC_HEADER), 1000L, 1);
        CorrectedBinaryMessage blockBits = new CorrectedBinaryMessage(96);
        blockBits.set(0);
        setCRC(blockBits, MBC_LAST_BLOCK_CRC_MASK);
        MBCContinuationBlock block = new MBCContinuationBlock(null, blockBits, null, slotType(DATA_TYPE_MBC_BLOCK),
            1000L, 1);
        return CSBKMessageFactory.create(header, List.of(block));
    }

    /**
     * Sends the CSBK through a control channel decoder state and returns the decode events.
     */
    private static List<IDecodeEvent> decode(CSBKMessage csbk)
    {
        Channel channel = new Channel("Control");
        channel.setDecodeConfiguration(new DecodeConfigDMR());
        DMRTrafficChannelManager manager = new DMRTrafficChannelManager(channel);
        List<IDecodeEvent> events = new ArrayList<>();
        manager.addDecodeEventListener(event -> {
            if(!events.contains(event))
            {
                events.add(event);
            }
        });

        DMRDecoderState state = new DMRDecoderState(channel, 1, manager);
        state.addDecodeEventListener(event -> {
            if(!events.contains(event))
            {
                events.add(event);
            }
        });
        state.receive(csbk);
        return events;
    }

    @Test
    public void grantWithProtectFlagIsNotParsed()
    {
        for(int opcode: new int[]{OPCODE_TALKGROUP_VOICE_GRANT, OPCODE_PRIVATE_VOICE_GRANT})
        {
            ProtectedCSBKMessage csbk = assertInstanceOf(ProtectedCSBKMessage.class, grant(opcode, true));
            assertFalse(csbk.isMultiBlock());
            assertEquals(Opcode.UNKNOWN, csbk.getOpcode());
            assertTrue(csbk.getIdentifiers().isEmpty());
            String text = csbk.toString();
            assertTrue(text.contains("CSBK PROTECTED RAW OPCODE:" + opcode), text);
            assertFalse(text.contains("ENCRYPTED"), text);
        }
    }

    @Test
    public void grantWithProtectFlagStartsNoCall()
    {
        assertTrue(decode(grant(OPCODE_TALKGROUP_VOICE_GRANT, true)).isEmpty());
        assertTrue(decode(grant(OPCODE_PRIVATE_VOICE_GRANT, true)).isEmpty());
    }

    @Test
    public void grantWithoutProtectFlagIsACall()
    {
        CSBKMessage talkgroup = assertInstanceOf(TalkgroupVoiceChannelGrant.class,
            grant(OPCODE_TALKGROUP_VOICE_GRANT, false));
        List<IDecodeEvent> events = decode(talkgroup);
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_GROUP, events.get(0).getEventType());
        String details = events.get(0).getDetails();
        assertTrue(details.startsWith("CHANNEL GRANT"), details);
        assertFalse(details.contains("ENCRYPTED"), details);

        CSBKMessage individual = assertInstanceOf(PrivateVoiceChannelGrant.class,
            grant(OPCODE_PRIVATE_VOICE_GRANT, false));
        events = decode(individual);
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_UNIT_TO_UNIT, events.get(0).getEventType());
        assertFalse(events.get(0).getDetails().contains("ENCRYPTED"), events.get(0).getDetails());
    }

    @Test
    public void protectFlagIsReadAfterCrcCorrection()
    {
        //A clear grant received with PF flipped is corrected and parsed
        CorrectedBinaryMessage clear = grantBits(OPCODE_TALKGROUP_VOICE_GRANT, true, false, CSBK_CRC_MASK);
        clear.flip(1);
        CSBKMessage corrected = assertInstanceOf(TalkgroupVoiceChannelGrant.class, create(clear));
        assertTrue(corrected.isValid());
        assertFalse(corrected.isProtectFlagSet());

        //A protected grant received with PF flipped is corrected and stays protected
        CorrectedBinaryMessage protectedBits = grantBits(OPCODE_TALKGROUP_VOICE_GRANT, true, true, CSBK_CRC_MASK);
        protectedBits.flip(1);
        CSBKMessage stillProtected = assertInstanceOf(ProtectedCSBKMessage.class, create(protectedBits));
        assertTrue(stillProtected.isValid());
    }

    @Test
    public void hyteraXptSequenceNumberIsNotTheProtectFlag()
    {
        //Hytera XPT site state carries a sequence number in bits 0 and 1
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.load(0, 2, 3);
        message.load(2, 6, OPCODE_HYTERA_XPT_SITE_STATE);
        message.load(8, 8, FID_HYTERA_68);
        setCRC(message, CSBK_CRC_MASK);

        HyteraXPTSiteState siteState = assertInstanceOf(HyteraXPTSiteState.class, create(message));
        assertTrue(siteState.isValid());
        assertEquals(3, siteState.getSequenceNumber());

        //Hytera XPT adjacent sites does too
        message = new CorrectedBinaryMessage(96);
        message.load(0, 2, 3);
        message.load(2, 6, OPCODE_HYTERA_XPT_ADJACENT_SITES);
        message.load(8, 8, FID_HYTERA_68);
        setCRC(message, CSBK_CRC_MASK);

        HyteraXPTAdjacentSites adjacentSites = assertInstanceOf(HyteraXPTAdjacentSites.class, create(message));
        assertTrue(adjacentSites.isValid());
    }

    @Test
    public void multiBlockWithProtectFlagIsNotParsed()
    {
        ProtectedCSBKMessage csbk = assertInstanceOf(ProtectedCSBKMessage.class, multiBlock(headerBits(true)));
        assertTrue(csbk.isMultiBlock());
        assertTrue(csbk.isValid());
        assertEquals(Opcode.UNKNOWN, csbk.getOpcode());
        assertTrue(csbk.getIdentifiers().isEmpty());
        String text = csbk.toString();
        assertTrue(text.contains("MULTI-BLOCK CSBK PROTECTED RAW OPCODE:" + OPCODE_TALKGROUP_VOICE_GRANT), text);
        assertTrue(decode(csbk).isEmpty());

        CSBKMessage clear = assertInstanceOf(TalkgroupVoiceChannelGrant.class, multiBlock(headerBits(false)));
        assertTrue(clear.isValid());
    }

    @Test
    public void multiBlockProtectFlagIsReadAfterCrcCorrection()
    {
        //A clear header received with PF flipped is corrected and parsed
        CorrectedBinaryMessage clear = headerBits(false);
        clear.flip(1);
        CSBKMessage corrected = assertInstanceOf(TalkgroupVoiceChannelGrant.class, multiBlock(clear));
        assertTrue(corrected.isValid());
        assertFalse(corrected.isProtectFlagSet());

        //A protected header received with PF flipped is corrected and stays protected
        CorrectedBinaryMessage protectedBits = headerBits(true);
        protectedBits.flip(1);
        CSBKMessage stillProtected = assertInstanceOf(ProtectedCSBKMessage.class, multiBlock(protectedBits));
        assertTrue(stillProtected.isValid());
    }
}
