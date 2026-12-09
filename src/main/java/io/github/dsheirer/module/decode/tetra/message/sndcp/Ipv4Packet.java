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


package io.github.dsheirer.module.decode.tetra.message.sndcp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Uncompressed IPv4 packet (IETF RFC 791) carried in an SNDCP N-PDU, with the UDP ports and payload (RFC 768) for a
 * UDP packet.
 * @param source address
 * @param destination address
 * @param protocol IP protocol number
 * @param sourcePort UDP source port, or -1
 * @param destinationPort UDP destination port, or -1
 * @param payload UDP payload for a UDP packet, otherwise the IP payload
 */
public record Ipv4Packet(int source, int destination, int protocol, int sourcePort, int destinationPort,
                         CorrectedBinaryMessage payload)
{
    public static final int PROTOCOL_UDP = 17;
    private static final IntField VERSION = IntField.range(0, 3);
    private static final IntField HEADER_LENGTH = IntField.range(4, 7);
    private static final IntField TOTAL_LENGTH = IntField.range(16, 31);
    private static final IntField PROTOCOL = IntField.range(72, 79);
    private static final IntField SOURCE = IntField.range(96, 127);
    private static final IntField DESTINATION = IntField.range(128, 159);
    private static final IntField PORT = IntField.range(0, 15);
    private static final IntField OCTET = IntField.range(0, 7);

    /**
     * Parses the IPv4 packet in the N-PDU
     * @return packet or null when the N-PDU isn't a complete enough IPv4 packet
     */
    public static Ipv4Packet parse(CorrectedBinaryMessage npdu)
    {
        if(npdu.size() < 160 || npdu.getInt(VERSION) != 4 || npdu.getInt(HEADER_LENGTH) < 5)
        {
            return null;
        }

        int headerEnd = npdu.getInt(HEADER_LENGTH) * 32;
        int end = Math.min(npdu.getInt(TOTAL_LENGTH) * 8, npdu.size());

        if(headerEnd > end)
        {
            return null;
        }

        int protocol = npdu.getInt(PROTOCOL);
        int source = npdu.getInt(SOURCE);
        int destination = npdu.getInt(DESTINATION);

        if(protocol == PROTOCOL_UDP && headerEnd + 64 <= end)
        {
            return new Ipv4Packet(source, destination, protocol, npdu.getInt(PORT, headerEnd),
                npdu.getInt(PORT, headerEnd + 16), npdu.getSubMessage(headerEnd + 64, end));
        }

        return new Ipv4Packet(source, destination, protocol, -1, -1, npdu.getSubMessage(headerEnd, end));
    }

    public boolean isUdp()
    {
        return sourcePort >= 0;
    }

    /**
     * Summary of the packet header: addresses, protocol and UDP ports
     */
    public String summary()
    {
        String summary = "IP " + address(source) + " > " + address(destination) + " PROTOCOL:" + protocol;
        return isUdp() ? summary + " UDP PORTS:" + sourcePort + " > " + destinationPort : summary;
    }

    public static String address(int address)
    {
        return ((address >>> 24) & 0xFF) + "." + ((address >>> 16) & 0xFF) + "." + ((address >>> 8) & 0xFF) + "." +
            (address & 0xFF);
    }
}
