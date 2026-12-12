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
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.PrivateVoiceChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.TalkgroupVoiceChannelGrant;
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
 * The CSBK Protect Flag (PF, TS 102 361-1 9.1.8 / Table 9.9 and 9.3.10 / Table 9.25) is reserved and doesn't
 * indicate encryption.  A channel grant with PF set is not an encrypted call.
 */
public class DMRCSBKProtectFlagTest
{
    private static final int CSBK_CRC_MASK = 0xA5A5;
    private static final int OPCODE_PRIVATE_VOICE_GRANT = 48;
    private static final int OPCODE_TALKGROUP_VOICE_GRANT = 49;
    private static final int LOGICAL_CHANNEL = 5;
    private static final int TARGET = 1234;
    private static final int SOURCE = 5678;

    /**
     * Creates a voice channel grant CSBK (TS 102 361-4 tables 7.12 and 7.11): LB = 1, PF, opcode, FID = 0, LPCN,
     * LCN = 0 (timeslot 1), target and source, with a valid CSBK CRC.
     */
    private static CSBKMessage grant(int opcode, boolean protectFlag)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.set(0);

        if(protectFlag)
        {
            message.set(1);
        }

        message.load(2, 6, opcode);
        message.load(8, 8, 0);
        message.load(16, 12, LOGICAL_CHANNEL);
        message.load(32, 24, TARGET);
        message.load(56, 24, SOURCE);

        int crc = CSBK_CRC_MASK ^ 0xFFFF;

        for(int i = message.nextSetBit(0); i >= 0 && i < 80; i = message.nextSetBit(i + 1))
        {
            crc ^= CRCDMR.CCITT_80_CHECKSUMS[i];
        }

        message.load(80, 16, crc);
        //Slot type data type CSBK (3), at the 4 bit offset SlotType uses
        CorrectedBinaryMessage slotTypeBits = new CorrectedBinaryMessage(24);
        slotTypeBits.load(8, 4, 3);
        SlotType slotType = new SlotType(slotTypeBits);

        CSBKMessage csbk = CSBKMessageFactory.create(null, message, null, slotType, 1000L, 1);
        assertTrue(csbk.isValid(), "test grant has a valid CRC");
        return csbk;
    }

    /**
     * Sends the grant through a control channel decoder state and returns the channel grant events.
     */
    private static List<IDecodeEvent> decode(CSBKMessage grant)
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
        state.receive(grant);
        return events;
    }

    @Test
    public void grantTextShowsProtectFlagNotEncryption()
    {
        String talkgroup = assertInstanceOf(TalkgroupVoiceChannelGrant.class,
            grant(OPCODE_TALKGROUP_VOICE_GRANT, true)).toString();
        assertFalse(talkgroup.contains("ENCRYPTED"), talkgroup);
        assertTrue(talkgroup.contains("PROTECT-FLAG"), talkgroup);

        String clear = grant(OPCODE_TALKGROUP_VOICE_GRANT, false).toString();
        assertFalse(clear.contains("PROTECT-FLAG"), clear);

        String individual = assertInstanceOf(PrivateVoiceChannelGrant.class,
            grant(OPCODE_PRIVATE_VOICE_GRANT, true)).toString();
        assertFalse(individual.contains("ENCRYPTED"), individual);
        assertTrue(individual.contains("PROTECT-FLAG"), individual);
    }

    @Test
    public void talkgroupGrantWithProtectFlagIsNotAnEncryptedCall()
    {
        List<IDecodeEvent> events = decode(grant(OPCODE_TALKGROUP_VOICE_GRANT, true));
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_GROUP, events.get(0).getEventType());
        String details = events.get(0).getDetails();
        assertTrue(details.startsWith("CHANNEL GRANT"), details);
        assertFalse(details.contains("ENCRYPTED"), details);
    }

    @Test
    public void privateGrantWithProtectFlagIsNotAnEncryptedCall()
    {
        List<IDecodeEvent> events = decode(grant(OPCODE_PRIVATE_VOICE_GRANT, true));
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_UNIT_TO_UNIT, events.get(0).getEventType());
        String details = events.get(0).getDetails();
        assertTrue(details.startsWith("CHANNEL GRANT"), details);
        assertFalse(details.contains("ENCRYPTED"), details);
    }

    @Test
    public void talkgroupGrantWithoutProtectFlagIsAGroupCall()
    {
        List<IDecodeEvent> events = decode(grant(OPCODE_TALKGROUP_VOICE_GRANT, false));
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_GROUP, events.get(0).getEventType());
        String details = events.get(0).getDetails();
        assertTrue(details.startsWith("CHANNEL GRANT"), details);
        assertFalse(details.contains("ENCRYPTED"), details);
    }
}
