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

package io.github.dsheirer.module.decode.tetrapol.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRAPOL talkgroup (open channel group identity, OG) identifier.
 */
public class TetrapolTalkgroupIdentifier extends TalkgroupIdentifier
{
    /**
     * Constructs an instance
     * @param value of the 12-bit group identity
     * @param role of the identifier
     */
    public TetrapolTalkgroupIdentifier(Integer value, Role role)
    {
        super(value, role);
    }

    /**
     * Creates a TO talkgroup identifier
     */
    public static TetrapolTalkgroupIdentifier createTo(int value)
    {
        return new TetrapolTalkgroupIdentifier(value, Role.TO);
    }

    /**
     * Creates an ANY role talkgroup identifier
     */
    public static TetrapolTalkgroupIdentifier createAny(int value)
    {
        return new TetrapolTalkgroupIdentifier(value, Role.ANY);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRAPOL;
    }
}
