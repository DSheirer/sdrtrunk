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
 * System ID and an alternate control channel of this site, or the control channel of an adjacent site.  Two words: the
 * system ID in the address of the first, then command 0x30B with the channel number in the low 10 bits of a 0x60xx
 * address.  The group flag of the second word indicates an adjacent site.
 */
public class AlternateControlChannel extends MotorolaTypeIIMessage
{
    private static final int CHANNEL_MASK = 0x3FF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the system ID
     * @param second word, with the channel number
     */
    public AlternateControlChannel(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, first, second);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.ALTERNATE_CONTROL_CHANNEL;
    }

    /**
     * System ID
     */
    public int getSystem()
    {
        return getWord(0).getAddress();
    }

    /**
     * Indicates if the channel is the control channel of an adjacent site and not of this site.
     */
    public boolean isAdjacentSite()
    {
        return getWord(1).isGroup();
    }

    /**
     * Control channel number
     */
    public int getChannelNumber()
    {
        return getWord(1).getAddress() & CHANNEL_MASK;
    }

    @Override
    public String toString()
    {
        return new StringBuilder(isAdjacentSite() ? "ADJACENT CONTROL CHANNEL" : "ALTERNATE CONTROL CHANNEL")
            .append(" SYSTEM:").append(formatSystem(getSystem())).append(" CHAN:").append(getChannelNumber())
            .toString();
    }
}
