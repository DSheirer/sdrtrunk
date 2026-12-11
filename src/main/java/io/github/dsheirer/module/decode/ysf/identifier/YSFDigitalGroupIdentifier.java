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

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * YSF Digital Group ID (DG-ID), carried in the Frame Information Channel squelch code field (0 - 127).  Radios and
 * repeaters use the DG-ID (0 - 99) to group stations, so it is the TO talkgroup of a call.  The specification
 * originally defined the field as the squelch code (SQL code), where 127 is the break-out code.
 */
public class YSFDigitalGroupIdentifier extends TalkgroupIdentifier
{
    /**
     * Constructs an instance
     * @param value DG-ID, 0 - 127
     * @param role TO
     */
    public YSFDigitalGroupIdentifier(Integer value, Role role)
    {
        super(value, role);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.YSF;
    }

    @Override
    public boolean isValid()
    {
        //DG-ID 0 is the default (all stations) group and is a valid value
        return getValue() >= 0;
    }

    /**
     * Creates a TO DG-ID identifier.
     */
    public static YSFDigitalGroupIdentifier createTo(int digitalGroupId)
    {
        return new YSFDigitalGroupIdentifier(digitalGroupId, Role.TO);
    }
}
