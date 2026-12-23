/*******************************************************************************
 * sdrtrunk
 * Copyright (C) 2014-2017 Dennis Sheirer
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
 *
 ******************************************************************************/
package io.github.dsheirer.source.tuner.channel;

import io.github.dsheirer.controller.channel.Channel.ChannelType;

public class TunerChannel implements Comparable<TunerChannel>
{
    private long mFrequency;
    private int mBandwidth;
    private ChannelType mChannelType = ChannelType.TRAFFIC;
    private String mOwner;

    public TunerChannel(long frequency, int bandwidth)
    {
        mFrequency = frequency;
        mBandwidth = bandwidth;
    }

    /**
     * Channel type this tuner channel is carrying.  A standard channel is a configured control or conventional
     * channel.  Tuners carrying a standard channel are the last choice for a retune to fit a traffic channel.
     */
    public ChannelType getChannelType()
    {
        return mChannelType;
    }

    public void setChannelType(ChannelType channelType)
    {
        mChannelType = channelType == null ? ChannelType.TRAFFIC : channelType;
    }

    public boolean isStandardChannel()
    {
        return mChannelType == ChannelType.STANDARD;
    }

    public boolean isTrafficChannel()
    {
        return mChannelType == ChannelType.TRAFFIC;
    }

    /**
     * Playlist channel this tuner channel belongs to.  For a traffic channel this is the control channel that
     * granted it.  Can be null.
     */
    public String getOwner()
    {
        return mOwner;
    }

    public void setOwner(String owner)
    {
        mOwner = owner;
    }

    public long getFrequency()
    {
        return mFrequency;
    }

    public void setFrequency(long frequency)
    {
        mFrequency = frequency;
    }

    public int getBandwidth()
    {
        return mBandwidth;
    }

    public void setBandwidth(int bandwidth)
    {
        mBandwidth = bandwidth;
    }

    public long getMinFrequency()
    {
        return mFrequency - (mBandwidth / 2);
    }

    public long getMaxFrequency()
    {
        return mFrequency + (mBandwidth / 2);
    }

    /**
     * Indicates if any part of this tuner channel overlaps the specified range
     */
    public boolean overlaps(long minimum, long maximum)
    {
        long channelMin = getMinFrequency();
        long channelMax = getMaxFrequency();

        return ((minimum <= channelMin && channelMin <= maximum) ||
            (minimum <= channelMax && channelMax <= maximum) ||
            (minimum <= channelMin && channelMax <= maximum) ||
            (channelMin <= minimum && maximum <= channelMax));
    }

    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        sb.append("Channel:").append(getFrequency()).append(" (").append(getMinFrequency());
        sb.append("-").append(getMaxFrequency()).append(")");

        return sb.toString();
    }

    @Override
    public int compareTo(TunerChannel otherLock)
    {
        return Long.compare(getFrequency(), otherLock.getFrequency());
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof TunerChannel)) return false;
        return compareTo((TunerChannel) o) == 0;
    }
}
