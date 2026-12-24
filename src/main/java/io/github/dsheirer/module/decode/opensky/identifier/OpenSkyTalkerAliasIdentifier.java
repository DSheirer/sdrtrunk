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

import io.github.dsheirer.identifier.alias.TalkerAliasIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * Calling unit's alias, eg LRV-210B
 */
public class OpenSkyTalkerAliasIdentifier extends TalkerAliasIdentifier
{
    /**
     * Constructs an instance
     * @param alias value
     */
    public OpenSkyTalkerAliasIdentifier(String alias)
    {
        super(alias);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.OPENSKY;
    }
}
