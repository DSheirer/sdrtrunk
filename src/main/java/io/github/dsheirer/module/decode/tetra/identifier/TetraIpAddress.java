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


package io.github.dsheirer.module.decode.tetra.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.ipv4.IPV4Address;
import io.github.dsheirer.identifier.ipv4.IPV4Identifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * IPv4 address of a TETRA packet data terminal or host
 */
public class TetraIpAddress extends IPV4Identifier
{
    public TetraIpAddress(IPV4Address address, Role role)
    {
        super(address, role);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRA;
    }

    public static TetraIpAddress createFrom(int address)
    {
        return new TetraIpAddress(new IPV4Address(address), Role.FROM);
    }

    public static TetraIpAddress createTo(int address)
    {
        return new TetraIpAddress(new IPV4Address(address), Role.TO);
    }
}
