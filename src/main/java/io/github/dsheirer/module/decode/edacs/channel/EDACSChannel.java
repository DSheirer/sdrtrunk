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

package io.github.dsheirer.module.decode.edacs.channel;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.protocol.Protocol;

/**
 * EDACS channel: a logical channel number (LCN) and its downlink frequency.  Channels are equal when they have the
 * same LCN.
 */
public class EDACSChannel implements IChannelDescriptor
{
    private final int mChannelNumber;
    private final long mDownlinkFrequency;

    /**
     * Constructs an instance
     * @param channelNumber logical channel number (LCN)
     * @param downlinkFrequency in Hertz, or 0 if the frequency of the LCN is not configured
     */
    public EDACSChannel(int channelNumber, long downlinkFrequency)
    {
        mChannelNumber = channelNumber;
        mDownlinkFrequency = downlinkFrequency;
    }

    /**
     * Logical channel number (LCN)
     */
    public int getChannelNumber()
    {
        return mChannelNumber;
    }

    @Override
    public long getDownlinkFrequency()
    {
        return mDownlinkFrequency;
    }

    @Override
    public long getUplinkFrequency()
    {
        return 0;
    }

    @Override
    public boolean isTDMAChannel()
    {
        return false;
    }

    @Override
    public int getTimeslotCount()
    {
        return 1;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.EDACS;
    }

    @Override
    public String toString()
    {
        return String.valueOf(mChannelNumber);
    }

    @Override
    public int hashCode()
    {
        return Integer.hashCode(mChannelNumber);
    }

    @Override
    public boolean equals(Object o)
    {
        return this == o || (o instanceof EDACSChannel that && mChannelNumber == that.mChannelNumber);
    }
}
