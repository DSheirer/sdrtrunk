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

/**
 * Candidate service message, service 0x49, in a complete IPv4 UDP datagram.
 * Keep this separate from registration state changes driven by the 000B service envelope.
 */
public final class ServiceDatagram extends LinkMessage
{
    private final int mHeader;

    private ServiceDatagram(byte[] information, int header)
    {
        super(new CorrectedBinaryMessage(BinaryMessage.from(information)));
        mHeader = header;
    }

    private static int unsignedShort(byte[] data, int offset)
    {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    /** One protocol octet, IPv4 header, UDP header and at least four service octets. */
    public static LinkMessage parse(byte[] data)
    {
        if(data.length >= 33 && (data[0] & 15) == 3 && (data[1] & 0xF0) == 0x40 && data[10] == 17 &&
            unsignedShort(data, 3) == data.length - 1 && (unsignedShort(data, 7) & 0xBFFF) == 0)
        {
            int udp = 1 + 4 * (data[1] & 15);
            int header = udp + 8;
            if(udp >= 21 && header + 4 <= data.length && unsignedShort(data, udp + 4) == data.length - udp)
            {
                PositionDatagram position = PositionDatagram.parse(data, header);
                if(position != null)
                {
                    return position;
                }
                CoverageDatagram coverage = CoverageDatagram.parse(data, header);
                if(coverage != null)
                {
                    return coverage;
                }
                if(data[header] == 0x49 && ServiceType.fromValue(data[header + 2] & 0xFF) != ServiceType.UNKNOWN)
                {
                    return new ServiceDatagram(data, header);
                }
            }
        }

        return new UnknownLinkMessage(new CorrectedBinaryMessage(BinaryMessage.from(data)));
    }

    public int getVersion()
    {
        return getOctet(getMessage(), mHeader + 1);
    }

    public ServiceType getServiceType()
    {
        return ServiceType.fromValue(getOctet(getMessage(), mHeader + 2));
    }

    /** Sequence number, probably as in ServiceMessage.getSequence() */
    public int getSequence()
    {
        return getOctet(getMessage(), mHeader + 3);
    }

    @Override
    public String toString()
    {
        return String.format("UDP SERVICE VERSION:%d %s SEQUENCE:%d", getVersion(), getServiceType(), getSequence());
    }
}
