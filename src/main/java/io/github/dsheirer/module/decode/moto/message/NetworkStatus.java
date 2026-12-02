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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Network status update.  One word, command 0x3BF.
 */
public class NetworkStatus extends StatusUpdate
{
    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the status
     */
    public NetworkStatus(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.NETWORK_STATUS;
    }
}
