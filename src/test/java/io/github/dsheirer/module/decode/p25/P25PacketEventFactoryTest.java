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

package io.github.dsheirer.module.decode.p25;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.ip.IPacket;
import io.github.dsheirer.module.decode.ip.PacketMessageFactory;
import io.github.dsheirer.module.decode.ip.ipv4.IPV4Packet;
import io.github.dsheirer.module.decode.ip.udp.UDPPacket;
import io.github.dsheirer.module.decode.ip.workorder.WorkOrderPacketTest;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the event for each type of packet, using made up packets.
 */
public class P25PacketEventFactoryTest
{
    private static final int UDP = 17;
    private static final int LRRP_PORT = 4001;
    /** Triggered location for radio 123456 at 22.5 north, 45 east */
    private static final String LOCATION = "0D0E2203123456662000000020000000";
    private static final String LOCATION_REQUEST = "09112203FFFFEE524464429C10625734318458";

    /** Location report from 10.0.0.1 to 10.0.0.2 */
    public static String locationPacket()
    {
        return ip(UDP, udp(LRRP_PORT, LOCATION));
    }

    private static String udp(int port, String payload)
    {
        return String.format("1388%04X%04X0000", port, 8 + payload.length() / 2) + payload;
    }

    private static String ip(int protocol, String payload)
    {
        String start = String.format("4500%04X0000400040%02X", 20 + payload.length() / 2, protocol);
        String addresses = "0A0000010A000002";
        int sum = 0;

        for(int x = 0; x < 36; x += 4)
        {
            sum += Integer.parseInt((start + addresses).substring(x, x + 4), 16);
        }

        return start + String.format("%04X", ~((sum & 0xFFFF) + (sum >> 16)) & 0xFFFF) + addresses + payload;
    }

    private static List<IDecodeEvent> events(IPacket packet)
    {
        return P25PacketEventFactory.create(packet, 1000, null, new MutableIdentifierCollection());
    }

    private static void check(String packet, DecodeEventType type, boolean describesPayload)
    {
        IPacket parsed = PacketMessageFactory.create(CorrectedBinaryMessage.loadHex(packet), 0);
        List<IDecodeEvent> events = events(parsed);
        assertEquals(1, events.size());
        assertEquals(type, events.getFirst().getEventType());
        assertEquals(1000, events.getFirst().getTimeStart());
        String payload = describesPayload ? ((UDPPacket)((IPV4Packet)parsed).getPayload()).getPayload() + " " : "";
        assertEquals(payload + parsed, events.getFirst().getDetails());
        assertEquals(type == DecodeEventType.LRRP ? Protocol.LRRP : Protocol.APCO25, events.getFirst().getProtocol());
    }

    @Test
    void eachPacketType()
    {
        check(ip(UDP, udp(6000, "0102030405060708")), DecodeEventType.UDP_PACKET, false);
        check(ip(UDP, udp(4005, "0002F000")), DecodeEventType.AUTOMATIC_REGISTRATION_SERVICE, true);
        check(ip(UDP, udp(231, "4D434750" + "00".repeat(80))), DecodeEventType.CELLOCATOR, true);
        check(ip(UDP, udp(LRRP_PORT, LOCATION_REQUEST)), DecodeEventType.LRRP, true);
        check(ip(1, "0800000000010001"), DecodeEventType.ICMP_PACKET, false);
        check(ip(6, "00".repeat(20)), DecodeEventType.IP_PACKET, false);
        check("60" + "00".repeat(39), DecodeEventType.UNKNOWN_PACKET, false);
        assertTrue(events(null).isEmpty());
    }

    private static void checkWorkOrder(String payload, DecodeEventType type)
    {
        IPacket parsed = PacketMessageFactory.create(CorrectedBinaryMessage.loadHex(ip(UDP, udp(17120, payload))), 0);
        List<IDecodeEvent> events = events(parsed);
        assertEquals(1, events.size());
        assertEquals(type, events.getFirst().getEventType());
        assertEquals(((UDPPacket)((IPV4Packet)parsed).getPayload()).getPayload() +
            " IP FROM:10.0.0.1 TO:10.0.0.2 UDP PORT FROM:5000 TO:17120", events.getFirst().getDetails());
        assertTrue(DecodeEventType.DATA_CALLS.contains(type));
    }

    @Test
    void workOrders()
    {
        checkWorkOrder(WorkOrderPacketTest.SESSION_START, DecodeEventType.WORK_ORDER_SESSION_START);
        checkWorkOrder(WorkOrderPacketTest.ACKNOWLEDGE, DecodeEventType.WORK_ORDER_ACKNOWLEDGE);
        checkWorkOrder(WorkOrderPacketTest.details("Text", 0), DecodeEventType.WORK_ORDER_DETAILS);
        checkWorkOrder(WorkOrderPacketTest.continued(), DecodeEventType.WORK_ORDER_DETAILS_CONTINUED);
        checkWorkOrder(WorkOrderPacketTest.status(), DecodeEventType.WORK_ORDER_STATUS);
        checkWorkOrder("004CCC4A0099", DecodeEventType.WORK_ORDER_UNKNOWN);
        //Other content on the same port
        check(ip(UDP, udp(17120, "0102030405060708")), DecodeEventType.UDP_PACKET, false);
    }

    @Test
    void locationIsMapped()
    {
        List<IDecodeEvent> events = events(PacketMessageFactory.create(CorrectedBinaryMessage.loadHex(locationPacket()), 0));
        assertEquals(List.of(DecodeEventType.LRRP, DecodeEventType.GPS),
            events.stream().map(IDecodeEvent::getEventType).toList());
        PlottableDecodeEvent location = assertInstanceOf(PlottableDecodeEvent.class, events.getLast());
        assertEquals(22.5, location.getLocation().getLatitude(), 0.0001);
        assertEquals(45, location.getLocation().getLongitude(), 0.0001);
    }
}
