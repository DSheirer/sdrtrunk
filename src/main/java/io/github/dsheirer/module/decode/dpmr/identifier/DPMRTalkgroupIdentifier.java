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

package io.github.dsheirer.module.decode.dpmr.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * dPMR Talkgroup (called party) identifier.  A dPMR called party address can be an individual MS or a talkgroup and the air interface doesn't distinguish them, so the called party is a talkgroup identifier for aliasing.
 */
public class DPMRTalkgroupIdentifier extends TalkgroupIdentifier
{
    /**
     * Constructs an instance
     * @param value 24-bit address
     * @param role of the identifier
     */
    public DPMRTalkgroupIdentifier(Integer value, Role role)
    {
        super(value, role);
    }

    /**
     * Creates a FROM identifier
     */
    public static DPMRTalkgroupIdentifier createFrom(int value)
    {
        return new DPMRTalkgroupIdentifier(value, Role.FROM);
    }

    /**
     * Creates a TO identifier
     */
    public static DPMRTalkgroupIdentifier createTo(int value)
    {
        return new DPMRTalkgroupIdentifier(value, Role.TO);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.DPMR;
    }
}
