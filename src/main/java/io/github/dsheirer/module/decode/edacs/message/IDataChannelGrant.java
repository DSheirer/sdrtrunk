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

package io.github.dsheirer.module.decode.edacs.message;

import io.github.dsheirer.identifier.Identifier;
import java.util.List;

/**
 * Control channel message for a data call that is assigned to a working channel.  There is no decoder for the data, so
 * the call is reported as an event and no traffic channel is started for it.
 */
public interface IDataChannelGrant
{
    /**
     * Logical channel number (LCN) of the working channel.  Values above 25 are call status values.
     */
    int getLcn();

    /**
     * Indicates if this message assigns the call to a working channel, and names a talkgroup or radio.
     */
    default boolean hasDataChannel()
    {
        return EDACSControlMessage.isChannel(getLcn()) && !getIdentifiers().isEmpty();
    }

    /**
     * Description of the call for the event details, without the working channel.
     */
    String getDataCallDetails();

    /**
     * Identifiers of the call
     */
    List<Identifier> getIdentifiers();

    /**
     * Time of the message
     */
    long getTimestamp();
}
