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

package io.github.dsheirer.module.decode.p25.phase2;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCP25;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.SuperframeSequence;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacPduType;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.GroupVoiceChannelUserAbbreviated;
import io.github.dsheirer.module.decode.p25.reference.ServiceOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * JUnit tests for the talker of a Phase 2 voice channel: the SACCH of the ultraframe's fourth superframe names the
 * inbound talker, so the talker is taken from the SACCH of the first three superframes only (TIA-102.BBAC-A 3.4).
 */
public class P25P2DecoderStateUltraframeTalkerTest
{
    private static final int TIMESLOT = 1;
    private static final int GROUP = 1001;
    private static final int TALKER = 0x12D687;
    private static final int INBOUND_TALKER = 0x12D688;
    private static final int[] PDU_TYPE = {0, 1, 2};
    private static final int[] SACCH_CRC = {168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179};
    private static final int[] FACCH_CRC = {144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154, 155};

    /**
     * Traffic channel manager that records the talker it is given with each current user update.
     */
    private static class RecordingManager extends P25TrafficChannelManager
    {
        private final List<Integer> mTalkers = new ArrayList<>();

        RecordingManager(Channel channel)
        {
            super(channel);
        }

        @Override
        public IChannelDescriptor processP2TrafficCurrentUser(long frequency, int timeslot,
                                                              IChannelDescriptor channelDescriptor,
                                                              ServiceOptions serviceOptions, MacOpcode macOpcode,
                                                              IdentifierCollection ic, long timestamp,
                                                              String additionalDetails, String context)
        {
            mTalkers.add(talker(ic));
            return null;
        }
    }

    /**
     * Talker in the collection, or 0 when there is none.
     */
    private static int talker(IdentifierCollection ic)
    {
        List<Identifier> from = ic.getIdentifiers(Role.FROM);
        return from.isEmpty() ? 0 : (Integer)from.get(0).getValue();
    }

    /**
     * Decodes an unscrambled FACCH or SACCH MAC ACTIVE PDU with a group voice channel user (0x01) for the talker,
     * in the superframe of the ultraframe.
     */
    private static MacMessage channelUser(DataUnitID dataUnitID, SuperframeSequence superframe, int talker)
    {
        boolean facch = dataUnitID.isFACCH();
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(facch ? 156 : 180);
        pdu.setInt(MacPduType.MAC_4_ACTIVE.ordinal(), PDU_TYPE);

        int[] structure = {0x01, 0x00, GROUP >> 8, GROUP & 0xFF, talker >> 16, (talker >> 8) & 0xFF, talker & 0xFF};
        int offset = MacMessageFactory.DEFAULT_MAC_STRUCTURE_INDEX;

        for(int octet : structure)
        {
            pdu.setByte(offset, (byte)octet);
            offset += 8;
        }

        int[] crcField = facch ? FACCH_CRC : SACCH_CRC;

        for(int crc = 0; crc < 4096; crc++)
        {
            pdu.setInt(crc, crcField);

            if(facch ? CRCP25.crc12_FACCH(pdu) : CRCP25.crc12_SACCH(pdu))
            {
                break;
            }
        }

        List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, dataUnitID, pdu, 0L, facch ? 144 : 168);
        assertEquals(1, messages.size(), "Expected one MAC structure: " + messages);
        assertInstanceOf(GroupVoiceChannelUserAbbreviated.class, messages.get(0).getMacStructure());
        messages.get(0).setSuperframeSequence(superframe);
        return messages.get(0);
    }

    /**
     * Talkers given to the traffic channel manager for the messages, in order.
     */
    private static List<Integer> talkers(MacMessage... messages)
    {
        Channel channel = new Channel("Test", Channel.ChannelType.TRAFFIC);
        RecordingManager manager = new RecordingManager(channel);
        P25P2DecoderState decoderState = new P25P2DecoderState(channel, TIMESLOT, manager, new PatchGroupManager());

        for(MacMessage message : messages)
        {
            decoderState.receive(message);
        }

        return manager.mTalkers;
    }

    @Test
    public void fourthSuperframeSacchDoesNotChangeTheTalker()
    {
        assertEquals(List.of(TALKER, TALKER, TALKER), talkers(
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.SUPERFRAME_3, TALKER),
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.SUPERFRAME_4, INBOUND_TALKER),
            channelUser(DataUnitID.SCRAMBLED_FACCH, SuperframeSequence.SUPERFRAME_4, TALKER)));
    }

    @Test
    public void talkerFromTheSacchOfTheFirstThreeSuperframes()
    {
        //No talker from the fourth superframe's SACCH, even when there is none yet
        assertEquals(List.of(0, INBOUND_TALKER, TALKER), talkers(
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.SUPERFRAME_4, TALKER),
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.SUPERFRAME_1, INBOUND_TALKER),
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.SUPERFRAME_2, TALKER)));
    }

    @Test
    public void talkerFromAnySacchWhileTheUltraframeIsUnknown()
    {
        assertEquals(List.of(TALKER, INBOUND_TALKER), talkers(
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.UNKNOWN, TALKER),
            channelUser(DataUnitID.SCRAMBLED_SACCH, SuperframeSequence.UNKNOWN, INBOUND_TALKER)));
    }

    @Test
    public void talkerFromAFacchInTheFourthSuperframe()
    {
        assertEquals(List.of(TALKER, INBOUND_TALKER), talkers(
            channelUser(DataUnitID.SCRAMBLED_FACCH, SuperframeSequence.SUPERFRAME_4, TALKER),
            channelUser(DataUnitID.SCRAMBLED_FACCH, SuperframeSequence.SUPERFRAME_4, INBOUND_TALKER)));
    }
}
