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

package io.github.dsheirer.module.decode.ysf.identifier;

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.string.StringIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * YSF amateur radio callsign, ie the source station of a call.  The value is the transmitted 10 character callsign
 * field without trailing spaces, as entered in the radio (it can carry a suffix, ie KD0WY/R for a repeater).
 */
public class YSFCallsignIdentifier extends StringIdentifier
{
    /**
     * Constructs an instance
     * @param value callsign, trimmed
     * @param role FROM or TO
     */
    public YSFCallsignIdentifier(String value, Role role)
    {
        super(value, IdentifierClass.USER, Form.CALLSIGN, role);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.YSF;
    }

    @Override
    public boolean isValid()
    {
        return getValue() != null && !getValue().isEmpty();
    }

    /**
     * Creates a FROM (source station) callsign.
     */
    public static YSFCallsignIdentifier createFrom(String callsign)
    {
        return new YSFCallsignIdentifier(callsign, Role.FROM);
    }

    /**
     * Creates a TO (destination station) callsign.
     */
    public static YSFCallsignIdentifier createTo(String callsign)
    {
        return new YSFCallsignIdentifier(callsign, Role.TO);
    }
}
