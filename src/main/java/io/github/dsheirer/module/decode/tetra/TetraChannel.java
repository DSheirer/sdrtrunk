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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRA radio frequency carrier with four timeslots.  A traffic channel decodes all four timeslots of the carrier, so
 * the descriptor identifies the carrier and not a timeslot.
 *
 * @param carrier number of the carrier (25 kHz steps within the frequency band)
 * @param downlinkFrequency of the carrier in Hertz
 */
public record TetraChannel(int carrier, long downlinkFrequency) implements IChannelDescriptor
{
    /**
     * Indicates if the downlink frequency is known
     */
    public boolean isValid()
    {
        return downlinkFrequency > 0;
    }

    @Override
    public long getDownlinkFrequency()
    {
        return downlinkFrequency;
    }

    /**
     * The uplink frequency isn't decoded: the duplex spacing value depends on the frequency band plan of the network.
     */
    @Override
    public long getUplinkFrequency()
    {
        return 0;
    }

    @Override
    public boolean isTDMAChannel()
    {
        return true;
    }

    @Override
    public int getTimeslotCount()
    {
        return 4;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRA;
    }

    @Override
    public String toString()
    {
        return "CARRIER " + carrier + (isValid() ? String.format(" %.5f MHz", downlinkFrequency / 1E6) : "");
    }
}
