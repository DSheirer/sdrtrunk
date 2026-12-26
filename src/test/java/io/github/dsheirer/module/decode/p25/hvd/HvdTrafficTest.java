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

package io.github.dsheirer.module.decode.p25.hvd;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.DecodeEventDuplicateDetector;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.ip.ipv4.IPV4Packet;
import io.github.dsheirer.module.decode.p25.P25FrequencyBandPreloadDataContent;
import io.github.dsheirer.module.decode.p25.P25PacketEventFactoryTest;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Nac;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.sndcp.ActivateTdsContextAccept;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.FrequencyBandUpdateTDMA;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic traffic in the format of the recordings */
class HvdTrafficTest
{
    private static final String NAC = "01A";
    private static final String RADIO = "123456";
    private static final int RADIO_VALUE = 0x123456;
    private static final String IDLE = control("7A0231F61A1A01057000000000000000000000000003", 0x80);
    private static final String RELEASE = control("82A4" + RADIO + "0".repeat(33) + "3", 0x80);
    /** UDP packet from 10.0.0.1 port 5000 to 10.0.0.2 port 6000 with a payload of 72 octets */
    private static final String PACKET = packet(72);
    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};

    @Test
    void voiceGrants()
    {
        HvdPayload grant = payload(control("83A40408AE82C24282C208AE82C208AE000000000003", 0x80));
        assertEquals(HvdPayload.Type.VOICE_GRANT, grant.getType());
        assertEquals(List.of("26/x01A", "2222", "8-706"), grant.getIdentifiers().stream().map(Object::toString).toList());
        assertNull(grant.getRadio());
        //Two calls, and the second structure repeats the first
        HvdPayload update = payload(control("4282C208AE829609D14282C208AE829609D100000003", 0x80));
        assertEquals(List.of("26/x01A", "2222", "8-706", "2513", "8-662"),
            update.getIdentifiers().stream().map(Object::toString).toList());
    }

    @Test
    void accessIsFoundInEachPosition()
    {
        for(int position = 0; position < 3; position++)
        {
            String empty = "0".repeat(8 * position);
            HvdPayload access = payload(control(pad(empty + RADIO + "85", 44), 0x85));
            assertEquals(HvdPayload.Type.ACCESS, access.getType());
            assertEquals(RADIO_VALUE, access.getRadio().getValue());
            assertEquals(5, access.getMessageNumber());
            assertFalse(access.isPage());
            assertTrue(payload(control(pad(empty + RADIO + "01", 44), 0x80)).isPage());
        }
    }

    @Test
    void radioAddressIsNotAnOpcode()
    {
        //Radio addresses that start with the opcodes of signaling messages
        for(String radio: List.of("42FFFF", "7A0231", "82A495", "83A404"))
        {
            HvdPayload access = payload(control(pad(radio + "85", 44), 0x85));
            assertEquals(HvdPayload.Type.ACCESS, access.getType());
            assertEquals(Integer.parseInt(radio, 16), access.getRadio().getValue());
        }
    }

    @Test
    void firstBlockOfUserDataHasNoNAC()
    {
        String[] slots = fragments(0x2A, false, "5100" + PACKET).split(" ");
        HvdPayload first = HvdPayload.decode(slots[0], 1);
        assertNull(first.getNAC());
        assertEquals(RADIO_VALUE, first.getRadio().getValue());
        HvdPayload second = HvdPayload.decode(slots[1], 2);
        assertEquals(0x01A, second.getNAC().getValue());
        assertNull(second.getRadio());
    }

    @Test
    void assemblesPacketFromFragments()
    {
        String[] slots = fragments(0x2A, false, "5100" + PACKET).split(" ");
        assertEquals(6, slots.length);
        List<HvdPacketMessage> packets = packets(frames(slots));
        assertEquals(1, packets.size());
        HvdPacketMessage message = packets.getFirst();
        assertTrue(message.isValid());
        assertEquals(RADIO_VALUE, message.getRadio().getValue());
        assertEquals(0x2A, message.getMessageNumber());
        IPV4Packet packet = assertInstanceOf(IPV4Packet.class, message.getPacket());
        assertEquals("10.0.0.1", packet.getHeader().getFromAddress().toString());
        assertEquals("10.0.0.2", packet.getHeader().getToAddress().toString());
        assertEquals(PACKET.length() * 4, packet.getMessage().size());
        assertEquals(PACKET, packet.getMessage().toHexString());
        assertEquals("Packets", new HvdMessageFilter().getKeyExtractor().apply(message));

        //Every length has to survive the padding
        for(int length = 1; length < 100; length++)
        {
            String content = packet(length);
            packets = packets(frames(fragments(1, false, "5100" + content).split(" ")));
            assertEquals(1, packets.size());
            assertEquals(content, ((IPV4Packet)packets.getFirst().getPacket()).getMessage().toHexString());
        }
    }

    @Test
    void discardsIncompleteMessages()
    {
        String[] slots = fragments(0x2A, false, "5100" + PACKET).split(" ");
        String failed = "1".repeat(69);

        for(int missing = 0; missing < slots.length; missing++)
        {
            String[] damaged = slots.clone();
            damaged[missing] = failed;
            //The next message has to be received after the incomplete message
            assertEquals(1, packets(frames(damaged) + frames(slots)).size(), "Missing " + missing);
        }

        //A fragment of another message
        String[] other = fragments(0x2B, false, "5100" + PACKET).split(" ");
        String[] mixed = slots.clone();
        mixed[2] = other[2];
        mixed[3] = other[3];
        assertTrue(packets(frames(mixed)).isEmpty());
    }

    @Test
    void rejectsInvalidPacketHeader()
    {
        String damaged = PACKET.substring(0, 24) + "0B" + PACKET.substring(26);
        List<HvdPacketMessage> packets = packets(frames(fragments(1, false, "5100" + damaged).split(" ")));
        assertEquals(1, packets.size());
        assertFalse(packets.getFirst().isValid());
        assertNull(packets.getFirst().getPacket());
        assertTrue(packets.getFirst().toString().contains("CRC-FAILED"));
    }

    @Test
    void assignsAddress()
    {
        String accept = "0103F10A000002000000000000000020800400000013A4020101040103050200C8060200C807020028";
        List<HvdPacketMessage> packets = packets(frames(fragments(7, true, accept).split(" ")));
        assertEquals(1, packets.size());
        assertTrue(packets.getFirst().isValid());
        var context = assertInstanceOf(ActivateTdsContextAccept.class, packets.getFirst().getSNDCPMessage());
        assertEquals("10.0.0.2", context.getIPAddress().toString());
        assertTrue(packets.getFirst().getIdentifiers().contains(context.getIPAddress()));
        //The same message without the checksum isn't valid when the flag is set
        String damaged = fragments(7, true, accept, 1);
        assertFalse(packets(frames(damaged.split(" "))).getFirst().isValid());
    }

    @Test
    void events()
    {
        String page = control(pad(RADIO + "01", 44), 0x80);
        String grant = control(pad(RADIO + "AB", 44), 0xAB);
        String acknowledge = control(RADIO + "20FFFFFFFFFFFFFFFFFF" + "0".repeat(17) + "1", 0x80);
        String[] data = fragments(0x2A, false, "5100" + PACKET).split(" ");
        String signal = frames(page, page) + frames(data) + frames(grant, grant, acknowledge, acknowledge) +
            frames(IDLE).repeat(30) + frames(RELEASE, RELEASE, RELEASE, RELEASE);
        List<IDecodeEvent> events = new ArrayList<>();
        //The manager sends each update of an event to the control channel
        List<IDecodeEvent> calls = new ArrayList<>();
        HvdDecoderState state = state(events, calls);
        List<DecoderStateEvent> states = new ArrayList<>();
        state.setDecoderStateListener(states::add);
        messages(frames(page, page)).forEach(state::receive);
        //The call shows when it starts, with the radio as the user of the channel
        assertEquals(1, calls.size());
        assertEquals("HVD DATA CHANNEL PAGED", calls.getFirst().getDetails());
        assertEquals(RADIO_VALUE, state.getIdentifierCollection().getToIdentifier().getValue());
        assertTrue(state.getIdentifierCollection().getIdentifiers().contains(APCO25Nac.create(0x01A)));
        assertTrue(calls.getFirst().getIdentifierCollection().getIdentifiers().contains(APCO25Nac.create(0x01A)));
        calls.clear();
        state = state(events, calls);
        state.setDecoderStateListener(states::add);
        messages(signal).forEach(state::receive);
        assertFalse(states.isEmpty());
        assertTrue(states.stream().allMatch(e -> e.getState() == State.DATA));
        assertEquals(List.of(DecodeEventType.UDP_PACKET), events.stream().map(IDecodeEvent::getEventType).toList());
        assertTrue(calls.size() > 1);
        assertTrue(calls.stream().allMatch(event -> event == calls.getFirst()));
        IDecodeEvent call = calls.getFirst();
        assertEquals(DecodeEventType.DATA_CALL, call.getEventType());
        assertEquals("HVD DATA CHANNEL PAGED MESSAGES:42,43", call.getDetails());
        assertEquals(RADIO_VALUE, call.getIdentifierCollection().getToIdentifier().getValue());
        assertTrue(call.getDuration() > 1800 && call.getDuration() < 2500, "Duration " + call.getDuration());
        assertNull(state.getIdentifierCollection().getToIdentifier());

        //A release that isn't received
        calls.clear();
        state = state(events, calls);
        messages(frames(grant, grant) + frames(IDLE).repeat(60)).forEach(state::receive);
        assertEquals("HVD DATA CHANNEL MESSAGES:43", calls.getFirst().getDetails());
        assertTrue(calls.getFirst().getDuration() < 100);
        assertNull(state.getIdentifierCollection().getToIdentifier());
    }

    @Test
    void simultaneousCallsAndChannelStop()
    {
        List<IDecodeEvent> calls = new ArrayList<>();
        HvdDecoderState state = state(new ArrayList<>(), calls);
        String first = control(pad(RADIO + "AB", 44), 0xAB);
        String second = control(pad("654321AC", 44), 0xAC);
        messages(frames(first, first, second, second) + frames(IDLE).repeat(5) + frames(first, first, second, second))
            .forEach(state::receive);
        assertEquals(2, calls.stream().distinct().count());
        assertTrue(calls.stream().allMatch(event -> event.getDuration() > 300));
        state.stop();
        assertNull(state.getIdentifierCollection().getToIdentifier());

        //A call after the channel restarts is a new event
        messages(frames(control(pad(RADIO + "AD", 44), 0xAD))).forEach(state::receive);
        assertEquals(3, calls.stream().distinct().count());
    }

    /** The band plan comes from the control channel, since HVD doesn't broadcast it */
    @Test
    void channelsHaveFrequencies()
    {
        List<IMessage> messages = new ArrayList<>();
        HvdDecoder decoder = new HvdDecoder();
        decoder.setMessageListener(messages::add);
        decoder.process(new P25FrequencyBandPreloadDataContent(List.of(new FrequencyBandUpdateTDMA(
            P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, CorrectedBinaryMessage.loadHex("B300833840640A250BC002AA"), 0, 0))));
        decoder.start();
        decoder.setSampleRate(38400, true);
        String grant = control("83A40408AE82C24282C208AE82C208AE000000000003", 0x80);
        decoder.getComplexSamplesListener().receive(HvdTestSignal.modulate(frames(grant, grant) + "00", 38400, 9600, 0, 0));
        APCO25Channel channel = assertInstanceOf(HvdMessage.class, messages.getFirst()).getIdentifiers().stream()
            .filter(APCO25Channel.class::isInstance).map(APCO25Channel.class::cast).findFirst().orElseThrow();
        assertTrue(messages.getFirst().toString().contains("TO:2222 CHAN:" + channel + " "));
        assertEquals(855_412_500L, channel.getDownlinkFrequency());
    }

    /** The control channel follows the voice grants. Traffic channels ignore them. */
    @Test
    void voiceGrantsHaveNoEvents()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        HvdDecoderState state = state(events, events);
        String grant = control("83A40408AE82C24282C208AE82C208AE000000000003", 0x80);
        messages(frames(grant, grant)).forEach(state::receive);
        assertTrue(events.isEmpty());
    }

    private static HvdDecoderState state(List<IDecodeEvent> events, List<IDecodeEvent> calls)
    {
        Channel channel = new Channel("HVD");
        channel.setDecodeConfiguration(new DecodeConfigP25HVD());
        P25TrafficChannelManager manager = new P25TrafficChannelManager(channel);
        manager.addDecodeEventListener(calls::add);
        HvdDecoderState state = new HvdDecoderState(manager);
        state.setDuplicateEventDetector(new DecodeEventDuplicateDetector());
        state.addDecodeEventListener(events::add);
        return state;
    }

    /** Packets have the same events as a Phase 1 channel */
    @Test
    void locationPacketEvents()
    {
        List<IDecodeEvent> events = new ArrayList<>();
        HvdDecoderState state = state(events, new ArrayList<>());
        String[] data = fragments(0x2A, false, "5100" + P25PacketEventFactoryTest.locationPacket()).split(" ");
        messages(frames(data)).forEach(state::receive);
        assertEquals(List.of(DecodeEventType.LRRP, DecodeEventType.GPS),
            events.stream().map(IDecodeEvent::getEventType).toList());

        for(IDecodeEvent event: events)
        {
            assertTrue(event.getIdentifierCollection().getIdentifiers().stream()
                .anyMatch(identifier -> identifier.getValue().equals(RADIO_VALUE)));
        }
    }

    private static HvdPayload payload(String slot)
    {
        return HvdPayload.decode(slot, 1);
    }

    private static String pad(String hex, int length)
    {
        return hex + "0".repeat(length - hex.length());
    }

    private static String control(String payload, int number)
    {
        return HvdTestSignal.slot(payload, NAC, 0, number);
    }

    /** Frames with the slots, followed by idle slots */
    private static String frames(String... slots)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < slots.length || x % 4 != 0; x++)
        {
            sb.append(x % 4 == 0 ? HvdTestSignal.SYNC : "").append(x < slots.length ? slots[x] : IDLE);
        }

        return sb.toString();
    }

    private static List<IMessage> messages(String signal)
    {
        List<IMessage> messages = new ArrayList<>();
        HvdBitstreamFramer framer = new HvdBitstreamFramer(messages::add, 1000);
        signal.chars().map(c -> Character.digit(c, 16)).forEach(value -> {
            framer.receive(DIBITS[value >> 2]);
            framer.receive(DIBITS[value & 3]);
        });
        return messages;
    }

    private static List<HvdPacketMessage> packets(String signal)
    {
        return messages(signal).stream().filter(HvdPacketMessage.class::isInstance).map(HvdPacketMessage.class::cast)
            .toList();
    }

    private static String fragments(int number, boolean crc, String data)
    {
        return fragments(number, crc, data, 0);
    }

    /** Encodes a message as space separated pairs of slots */
    private static String fragments(int number, boolean crc, String data, int crcError)
    {
        if(crc)
        {
            int value = HvdPacketMessage.getCRC(io.github.dsheirer.bits.CorrectedBinaryMessage.loadHex(data));
            data = String.format("%04X", value ^ crcError) + data;
        }

        int count = 1 + Math.max(0, Math.ceilDiv(data.length() - 76, 80));
        int pad = 38 + 40 * (count - 1) - data.length() / 2;
        String remaining = pad(data, data.length() + 2 * pad);
        List<String> slots = new ArrayList<>();

        for(int x = 0; x < count; x++)
        {
            String header = RADIO + String.format("%02X", count - x) +
                (x == 0 ? String.format("20%02X", pad | (crc ? 0x80 : 0)) : "") + String.format("%02X", number);
            int length = 90 - header.length();
            String fragment = header + remaining.substring(0, length);
            remaining = remaining.substring(length);
            int trailer = x == count - 1 ? 0x80 | number : 0x80;
            slots.add(HvdTestSignal.slot(fragment.substring(0, 44), fragment.substring(44, 47), 2, trailer));
            slots.add(HvdTestSignal.slot(fragment.substring(47) + (x == 0 ? "0" : "1"), NAC, 2, trailer));
        }

        return String.join(" ", slots);
    }

    private static String packet(int payload)
    {
        String header = String.format("4500%04X000040003C11", 28 + payload);
        String addresses = "0A0000010A000002";
        int sum = 0;

        for(int x = 0; x < 20; x += 4)
        {
            sum += Integer.parseInt(header.substring(x, x + 4), 16);
        }

        for(int x = 0; x < 16; x += 4)
        {
            sum += Integer.parseInt(addresses.substring(x, x + 4), 16);
        }

        sum = (sum & 0xFFFF) + (sum >> 16);
        StringBuilder sb = new StringBuilder(header).append(String.format("%04X", ~sum & 0xFFFF)).append(addresses);
        sb.append(String.format("13881770%04X0000", 8 + payload));

        for(int x = 0; x < payload; x++)
        {
            sb.append(String.format("%02X", x + 1));
        }

        return sb.toString();
    }
}
