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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyIpAddress;
import java.util.Optional;

/**
 * Accepts the registration of a unit's IP address.  The address is followed by elements that each have a tag, a length
 * and a value.  The lengths of all of the observed messages are consistent, and the meanings of the values are inferred.
 */
public class RegistrationAccept extends LinkMessage
{
    //The address starts with four octets, 07310000, that have always been the same
    private static final IntField IP_ADDRESS = IntField.range(48, 79);
    private static final int ELEMENTS_OCTET = 10;
    private static final int TAG_LIFETIME = 0x05;
    private static final int TAG_GATEWAY = 0x64;
    private static final int TAG_PORT = 0x65;
    //Tag 69 is 0 or 1, and doesn't change for a unit.  Its meaning is unknown.
    private static final int TAG_LIFETIME_MINUTES = 0x6B;
    //Value of the registration element: an octet that has always been zero, and sometimes a service message
    private static final int SERVICE_OCTET = 1;
    private static final int GATEWAY_OCTETS = 8;
    private static final IntField GATEWAY = IntField.range(32, 63);
    private static final IntField VALUE_16 = IntField.length16(0);

    RegistrationAccept(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int octet = ELEMENTS_OCTET;

        while(octet < getOctets(message))
        {
            if(octet + lengthOctets(getOctet(message, octet)) >= getOctets(message))
            {
                return false;
            }

            octet = next(message, octet);
        }

        return octet == getOctets(message) && octet > ELEMENTS_OCTET;
    }

    /** Octets in the length of an element.  Tags 67 and 68 have a longer length. */
    private static int lengthOctets(int tag)
    {
        return tag == ServiceMessage.TAG_REGISTRATION || tag == ServiceMessage.TAG_SERVICE ? 2 : 1;
    }

    private static int length(CorrectedBinaryMessage message, int octet)
    {
        return lengthOctets(getOctet(message, octet)) == 1 ? getOctet(message, octet + 1) :
            getOctet(message, octet + 1) << 8 | getOctet(message, octet + 2);
    }

    /** Octet that follows an element */
    private static int next(CorrectedBinaryMessage message, int octet)
    {
        return octet + 1 + lengthOctets(getOctet(message, octet)) + length(message, octet);
    }

    /** First bit of an element's value, or -1 if the element isn't present with the length */
    private int find(int tag, int length)
    {
        for(int octet = ELEMENTS_OCTET; octet < getOctets(getMessage()); octet = next(getMessage(), octet))
        {
            if(getOctet(getMessage(), octet) == tag && length(getMessage(), octet) == length)
            {
                return 8 * (octet + 1 + lengthOctets(tag));
            }
        }

        return -1;
    }

    /**
     * IP address of the unit
     */
    public OpenSkyIpAddress getAddress()
    {
        return OpenSkyIpAddress.createFrom(getMessage().getInt(IP_ADDRESS));
    }

    /**
     * Registration lifetime in seconds, or -1: 1200 in 2020 and 2024, and 3600 in 2025, on DART, and 600 on Centerpoint
     * Energy, where units register again every 600 seconds.
     */
    public int getLifetime()
    {
        int offset = find(TAG_LIFETIME, 2);
        return offset < 0 ? -1 : getMessage().getInt(VALUE_16, offset);
    }

    /**
     * Probably the registration lifetime in minutes, or -1 if the message doesn't have it.  This is inferred: it has always
     * been getLifetime() / 60, in the messages of both DART (60, since 2025) and Centerpoint Energy (10).
     */
    public int getLifetimeMinutes()
    {
        int offset = find(TAG_LIFETIME_MINUTES, 2);
        return offset < 0 ? -1 : getMessage().getInt(VALUE_16, offset);
    }

    /**
     * IP address that is the same for all units, probably of the network's gateway, or null
     */
    public OpenSkyIpAddress getGateway()
    {
        int offset = find(TAG_GATEWAY, GATEWAY_OCTETS);
        return offset < 0 ? null : OpenSkyIpAddress.createFrom(getMessage().getInt(GATEWAY, offset));
    }

    /**
     * Value that follows the gateway, probably its port (11808), or -1
     */
    public int getPort()
    {
        int offset = find(TAG_PORT, 2);
        return offset < 0 ? -1 : getMessage().getInt(VALUE_16, offset);
    }

    /**
     * Service message in the last element, or empty for most accepts.  It has been a network acknowledge with the unit's
     * profile positions.
     */
    public Optional<EmbeddedServiceMessage> getServiceMessage()
    {
        for(int octet = ELEMENTS_OCTET; octet < getOctets(getMessage()); octet = next(getMessage(), octet))
        {
            if(getOctet(getMessage(), octet) == ServiceMessage.TAG_REGISTRATION &&
                next(getMessage(), octet) == getOctets(getMessage()))
            {
                int start = octet + 1 + lengthOctets(ServiceMessage.TAG_REGISTRATION) + SERVICE_OCTET;
                return Optional.of(new EmbeddedServiceMessage(getMessage(), 8 * start))
                    .filter(EmbeddedServiceMessage::isValid);
            }
        }

        return Optional.empty();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("REGISTRATION ACCEPT IP:").append(getAddress());

        if(getLifetime() >= 0)
        {
            sb.append(" LIFETIME:").append(getLifetime());
        }

        if(getGateway() != null)
        {
            sb.append(" GATEWAY:").append(getGateway());

            if(getPort() >= 0)
            {
                sb.append(':').append(getPort());
            }
        }

        getServiceMessage().ifPresent(service -> sb.append(" SERVICE:").append(service));

        return sb.toString();
    }
}
