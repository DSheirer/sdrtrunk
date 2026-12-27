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
package io.github.dsheirer.module.decode.opensky.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.ipv4.IPV4Address;
import io.github.dsheirer.identifier.ipv4.IPV4Identifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * IP address that the network registers for a unit
 */
public class OpenSkyIpAddress extends IPV4Identifier
{
    private OpenSkyIpAddress(IPV4Address value, Role role)
    {
        super(value, role);
    }

    /**
     * Creates the address of the unit that an event is from
     */
    public static OpenSkyIpAddress createFrom(int address)
    {
        return new OpenSkyIpAddress(new IPV4Address(address), Role.FROM);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.OPENSKY;
    }
}
