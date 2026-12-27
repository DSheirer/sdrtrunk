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

package io.github.dsheirer.module.decode.m17.identifier;

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.string.StringIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * M17 station: an amateur radio callsign, a reflector or hash address, or the broadcast address (@ALL).
 */
public class M17CallsignIdentifier extends StringIdentifier
{
    /**
     * Constructs an instance
     * @param value of the decoded address
     * @param role FROM or TO
     */
    public M17CallsignIdentifier(String value, Role role)
    {
        super(value, IdentifierClass.USER, Form.CALLSIGN, role);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.M17;
    }

    @Override
    public boolean isValid()
    {
        return getValue() != null && !getValue().isEmpty();
    }

    /**
     * Creates a FROM (source) identifier
     * @param address 48-bit value
     */
    public static M17CallsignIdentifier createFrom(long address)
    {
        return new M17CallsignIdentifier(M17Address.decode(address), Role.FROM);
    }

    /**
     * Creates a TO (destination) identifier
     * @param address 48-bit value
     */
    public static M17CallsignIdentifier createTo(long address)
    {
        return new M17CallsignIdentifier(M17Address.decode(address), Role.TO);
    }
}
