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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the events from data messages on a Phase 2 traffic channel (Motorola TDMA data channel).
 */
public class P25P2DecoderStateDataEventTest
{
    private static final int TIMESLOT = 1;
    private static final int DATCH_MAX_INDEX = 136;

    /**
     * Events for the message, with a standard or traffic channel.
     * @param count of times that the message is received
     * @param octets of the MAC PDU, without the CRC
     */
    private static List<IDecodeEvent> events(Channel.ChannelType channelType, int count, int... octets)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(152);

        for(int x = 0; x < octets.length; x++)
        {
            pdu.setByte(x * 8, (byte)octets[x]);
        }

        int crc = 0;

        for(int x = 0; x < DATCH_MAX_INDEX; x++)
        {
            boolean feedback = ((crc & 0x8000) != 0) ^ pdu.get(x);
            crc = (crc << 1) & 0xFFFF;
            crc ^= feedback ? 0x1021 : 0;
        }

        pdu.setByte(136, (byte)((crc ^ 0xFFFF) >> 8));
        pdu.setByte(144, (byte)(crc ^ 0xFFFF));

        List<IDecodeEvent> events = new ArrayList<>();
        Channel channel = new Channel("Test", channelType);
        P25P2DecoderState state = new P25P2DecoderState(channel, TIMESLOT, new P25TrafficChannelManager(channel),
            new PatchGroupManager());
        state.addDecodeEventListener(events::add);

        for(int x = 0; x < count; x++)
        {
            List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, DataUnitID.SCRAMBLED_DATCH, pdu, x * 1000L,
                DATCH_MAX_INDEX);
            assertTrue(messages.stream().allMatch(MacMessage::isValid));
            messages.forEach(state::receive);
        }

        return events;
    }

    private static String describe(IDecodeEvent event)
    {
        return event.getIdentifierCollection().getToIdentifier() + " " + event.getDetails();
    }

    @Test
    void everyHandleAssignmentIsAnEvent()
    {
        List<IDecodeEvent> events = events(Channel.ChannelType.TRAFFIC, 2,
            0x00, 0x86, 0x90, 0x07, 0x12, 0x00, 0x00, 0x01, 0x86, 0x90, 0x07, 0xCD, 0x00, 0x00, 0x02);
        String first = "1 TDMA INBOUND DATA - HANDLE:12";
        String second = "2 TDMA INBOUND DATA - HANDLE:CD";
        assertEquals(List.of(first, second, first, second),
            events.stream().map(P25P2DecoderStateDataEventTest::describe).toList());
        assertTrue(events.stream().allMatch(event -> event.getEventType() == DecodeEventType.DATA_CALL));
    }

    @Test
    void everyDataChannelGrantOnTrafficChannelIsAnEvent()
    {
        List<IDecodeEvent> events = events(Channel.ChannelType.TRAFFIC, 2,
            0x00, 0x54, 0x01, 0x30, 0x40, 0xFF, 0xFF, 0x00, 0x00, 0x03);
        assertEquals(2, events.size());
        assertEquals("3 DATA CHANNEL GRANT NSAPI:1 HALF DUPLEX CIRCUIT MODE", describe(events.getFirst()));
        assertEquals(DecodeEventType.DATA_CALL, events.getFirst().getEventType());
        assertTrue(events.getFirst().getChannelDescriptor().toString().startsWith("3-64"));
    }

    @Test
    void encryptedDataChannelGrant()
    {
        List<IDecodeEvent> events = events(Channel.ChannelType.TRAFFIC, 1,
            0x00, 0x54, 0x41, 0x30, 0x40, 0xFF, 0xFF, 0x00, 0x00, 0x03);
        assertEquals(DecodeEventType.DATA_CALL_ENCRYPTED, events.getFirst().getEventType());
    }

    @Test
    void controlChannelGrantIsLeftToTheTrafficChannelManager()
    {
        assertTrue(events(Channel.ChannelType.STANDARD, 1,
            0x00, 0x54, 0x01, 0x30, 0x40, 0xFF, 0xFF, 0x00, 0x00, 0x03).isEmpty());
    }
}
