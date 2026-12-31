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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Candidate service message, service 0x49, in a complete IPv4 UDP datagram.
 * Keep this separate from registration state changes driven by the 000B service envelope.
 */
public final class ServiceDatagram extends ServicePayload
{
    //One protocol octet precedes the IPv4 header
    private static final IntField PROTOCOL = IntField.length4(4);
    private static final int PROTOCOL_DATAGRAM = 3;
    private static final int IP_OCTET = 1;
    private static final IntField IP_VERSION = IntField.length4(8);
    private static final IntField IP_HEADER_WORDS = IntField.length4(12);
    private static final int MINIMUM_IP_HEADER_WORDS = 5;
    private static final IntField IP_LENGTH = IntField.length16(24);
    //The reserved flag, more fragments flag and fragment offset are zero when the datagram isn't fragmented
    private static final IntField IP_RESERVED_FLAG = IntField.range(56, 56);
    private static final IntField IP_FRAGMENT = IntField.range(58, 71);
    private static final IntField IP_PROTOCOL = IntField.length8(80);
    private static final int IP_PROTOCOL_UDP = 17;
    //Relative to the UDP header
    private static final IntField UDP_LENGTH = IntField.length16(32);
    private static final int UDP_HEADER_OCTETS = 8;
    private static final int MINIMUM_SERVICE_OCTETS = 4;
    private static final int MINIMUM_OCTETS = 33;
    //Relative to the UDP payload
    private static final IntField SERVICE = IntField.length8(0);
    private static final int SERVICE_MESSAGE = 0x49;
    private static final IntField TYPE = IntField.length8(16);

    private ServiceDatagram(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /**
     * Creates the message for a datagram, or an unknown message if the datagram isn't valid or isn't recognized
     */
    public static LinkMessage parse(byte[] data)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.from(data));

        if(isUdp(message))
        {
            int offset = 8 * (getUdpOctet(message) + UDP_HEADER_OCTETS);

            if(ServiceControlDatagram.isValid(message, offset))
            {
                return new ServiceControlDatagram(message, offset);
            }

            if(PositionDatagram.isValid(message, offset))
            {
                return new PositionDatagram(message, offset);
            }

            if(CoverageDatagram.isValid(message, offset))
            {
                return new CoverageDatagram(message, offset);
            }

            if(isValid(message, offset))
            {
                return new ServiceDatagram(message, offset);
            }
        }

        return new UnknownLinkMessage(message);
    }

    private static int getUdpOctet(CorrectedBinaryMessage message)
    {
        return IP_OCTET + 4 * message.getInt(IP_HEADER_WORDS);
    }

    /**
     * Indicates if the message is a complete UDP datagram
     */
    private static boolean isUdp(CorrectedBinaryMessage message)
    {
        int octets = getOctets(message);

        if(octets < MINIMUM_OCTETS || message.getInt(PROTOCOL) != PROTOCOL_DATAGRAM || message.getInt(IP_VERSION) != 4 ||
            message.getInt(IP_HEADER_WORDS) < MINIMUM_IP_HEADER_WORDS || message.getInt(IP_PROTOCOL) != IP_PROTOCOL_UDP ||
            message.getInt(IP_LENGTH) != octets - IP_OCTET || message.getInt(IP_RESERVED_FLAG) != 0 ||
            message.getInt(IP_FRAGMENT) != 0)
        {
            return false;
        }

        int udp = getUdpOctet(message);
        return udp + UDP_HEADER_OCTETS + MINIMUM_SERVICE_OCTETS <= octets &&
            message.getInt(UDP_LENGTH, 8 * udp) == octets - udp;
    }

    private static boolean isValid(CorrectedBinaryMessage message, int offset)
    {
        ServiceType type = ServiceType.fromValue(message.getInt(TYPE, offset), getOctets(message) - offset / 8);
        return message.getInt(SERVICE, offset) == SERVICE_MESSAGE && type != ServiceType.UNKNOWN &&
            (!type.isAlert() || new AlertService(message, offset).isValid());
    }

    /** Sequence number, probably as in ServiceMessage.getSequence() */
    public int getSequence()
    {
        return getServiceInt(SEQUENCE);
    }

    @Override
    public String toString()
    {
        return String.format("UDP SERVICE VERSION:%d %s SEQUENCE:%d", getVersion(), getServiceType(), getSequence()) +
            describeService();
    }
}
