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
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCP25;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacPduType;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.GroupVoiceChannelGrantUpdateMultipleImplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.ProtectedMacStructure;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.PushToTalk;
import io.github.dsheirer.module.decode.p25.reference.ServiceOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A MAC PDU with the protected (P) bit set has encrypted contents.  TIA-102.BBAD-A 4.3: receivers that don't support
 * the protection method discard it, so it's not parsed or acted on.
 */
public class P25P2ProtectedMacTest
{
    private static final int TIMESLOT = 1;
    private static final int SACCH_MAX_INDEX = 168;
    private static final int[] SACCH_CRC = {168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179};
    private static final int[] PDU_TYPE = {0, 1, 2};
    private static final int PROTECTED = 7;

    /**
     * Traffic channel manager that records channel updates and current user calls.
     */
    private static class RecordingManager extends P25TrafficChannelManager
    {
        private final List<APCO25Channel> mChannelUpdates = new ArrayList<>();
        private final List<String> mCurrentUsers = new ArrayList<>();

        RecordingManager(Channel channel)
        {
            super(channel);
        }

        @Override
        public void processP2ChannelUpdate(APCO25Channel channel, ServiceOptions serviceOptions, IdentifierCollection ic,
                                           MacOpcode macOpcode, long timestamp, String context)
        {
            mChannelUpdates.add(channel);
        }

        @Override
        public IChannelDescriptor processP2TrafficCurrentUser(long frequency, int timeslot,
                                                              IChannelDescriptor channelDescriptor,
                                                              ServiceOptions serviceOptions, MacOpcode macOpcode,
                                                              IdentifierCollection ic, long timestamp,
                                                              String additionalDetails, String context)
        {
            mCurrentUsers.add(context);
            return channelDescriptor;
        }

        @Override
        public void processP2TrafficVoice(long frequency, int timeslot, long timestamp)
        {
            //No tracked call
        }
    }

    /**
     * Decodes a SACCH MAC PDU of the type, carrying the octets that follow the header, with a valid CRC-12.
     */
    private static List<MacMessage> decode(MacPduType type, boolean protect, int... octets)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(180);
        pdu.setInt(type.ordinal(), PDU_TYPE);
        pdu.set(PROTECTED, protect);

        int offset = MacMessageFactory.DEFAULT_MAC_STRUCTURE_INDEX;

        for(int octet : octets)
        {
            pdu.setByte(offset, (byte)octet);
            offset += 8;
        }

        for(int crc = 0; crc < 4096; crc++)
        {
            pdu.setInt(crc, SACCH_CRC);

            if(CRCP25.crc12_SACCH(pdu))
            {
                break;
            }
        }

        return MacMessageFactory.create(TIMESLOT, DataUnitID.UNSCRAMBLED_SACCH, pdu, 0L, SACCH_MAX_INDEX);
    }

    /**
     * Group voice channel grant update, multiple implicit: three of service options, channel, group.
     */
    private static List<MacMessage> grantUpdate(boolean protect)
    {
        return decode(MacPduType.MAC_4_ACTIVE, protect, 0x05,
            0x00, 0x10, 0x64, 0x03, 0xE9,
            0x00, 0x10, 0xC8, 0x03, 0xEA,
            0x00, 0x11, 0x2C, 0x03, 0xEB);
    }

    /**
     * Push-to-talk: clear (algorithm 0x80), source 123456, group 1001.
     */
    private static List<MacMessage> pushToTalk(boolean protect)
    {
        return decode(MacPduType.MAC_1_PTT, protect,
            0, 0, 0, 0, 0, 0, 0, 0, 0, //Message indicator
            0x80, 0x00, 0x00, //Algorithm, key
            0x01, 0xE2, 0x40, //Source
            0x03, 0xE9); //Group
    }

    /**
     * Processes the messages with a decoder state.
     * @return the manager, and the decoder state events in the second argument
     */
    private static RecordingManager process(List<MacMessage> messages, List<DecoderStateEvent> stateEvents)
    {
        Channel channel = new Channel("Test");
        RecordingManager manager = new RecordingManager(channel);
        P25P2DecoderState decoderState = new P25P2DecoderState(channel, TIMESLOT, manager, new PatchGroupManager());
        decoderState.setDecoderStateListener(stateEvents::add);

        for(MacMessage message : messages)
        {
            decoderState.receive(message);
        }

        return manager;
    }

    @Test
    public void clearGrantUpdateIsActedOn()
    {
        List<MacMessage> messages = grantUpdate(false);
        assertInstanceOf(GroupVoiceChannelGrantUpdateMultipleImplicit.class, messages.get(0).getMacStructure());
        assertEquals(3, process(messages, new ArrayList<>()).mChannelUpdates.size());
    }

    @Test
    public void protectedPduIsOneUnparsedMessage()
    {
        List<MacMessage> messages = grantUpdate(true);
        assertEquals(1, messages.size(), messages.toString());
        MacMessage message = messages.get(0);
        assertTrue(message.isValid(), "A protected PDU with a good CRC is still a valid message: " + message);
        assertTrue(message.isProtected());
        assertEquals(MacPduType.MAC_4_ACTIVE, message.getMacPduType());
        assertInstanceOf(ProtectedMacStructure.class, message.getMacStructure());
        assertEquals(MacOpcode.UNKNOWN, message.getMacStructure().getOpcode());
        assertTrue(message.getIdentifiers().isEmpty(), message.getIdentifiers().toString());
        assertTrue(message.toString().contains("PROTECTED"), message.toString());
    }

    @Test
    public void protectedPduLogsTheWholePdu()
    {
        //A dump cut at the last set bit would be shorter for the push-to-talk, which ends in zeros
        String grantUpdate = grantUpdate(true).get(0).toString();
        String pushToTalk = pushToTalk(true).get(0).toString();
        assertEquals(grantUpdate.substring(grantUpdate.indexOf("MSG:")).length(),
            pushToTalk.substring(pushToTalk.indexOf("MSG:")).length(), grantUpdate + " / " + pushToTalk);
    }

    @Test
    public void protectedSignalPduIsDiscarded()
    {
        List<DecoderStateEvent> stateEvents = new ArrayList<>();
        process(decode(MacPduType.MAC_0_SIGNAL, true, 0x00), stateEvents);
        assertTrue(stateEvents.isEmpty(), stateEvents.toString());
    }

    @Test
    public void protectedGrantUpdateIsNotActedOn()
    {
        assertTrue(process(grantUpdate(true), new ArrayList<>()).mChannelUpdates.isEmpty(),
            "Protected grant update was reported to the traffic channel manager");
    }

    @Test
    public void clearPushToTalkStartsCall()
    {
        List<MacMessage> messages = pushToTalk(false);
        assertInstanceOf(PushToTalk.class, messages.get(0).getMacStructure());
        List<DecoderStateEvent> stateEvents = new ArrayList<>();
        assertEquals(1, process(messages, stateEvents).mCurrentUsers.size());
        assertTrue(stateEvents.stream().anyMatch(e -> e.getEvent() == DecoderStateEvent.Event.START),
            stateEvents.toString());
    }

    @Test
    public void protectedPushToTalkIsNotActedOn()
    {
        List<DecoderStateEvent> stateEvents = new ArrayList<>();
        assertTrue(process(pushToTalk(true), stateEvents).mCurrentUsers.isEmpty(),
            "Protected push-to-talk was reported to the traffic channel manager");
        assertFalse(stateEvents.stream().anyMatch(e -> e.getEvent() == DecoderStateEvent.Event.START),
            stateEvents.toString());
    }
}
