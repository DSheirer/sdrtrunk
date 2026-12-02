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

package io.github.dsheirer.module.decode.edacs.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * EDACS talkgroup identifier, a 16-bit value on an Extended Addressing system.  Talkgroup 0 is the system all call.
 */
public class EDACSTalkgroup extends TalkgroupIdentifier
{
    public static final int ALLCALL_TALKGROUP = 0;

    /**
     * Constructs an instance
     * @param value of the talkgroup
     */
    public EDACSTalkgroup(int value)
    {
        super(value, Role.TO);
    }

    /**
     * Every value is a talkgroup: 0 is the system all call.
     */
    @Override
    public boolean isValid()
    {
        return true;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.EDACS;
    }
}
