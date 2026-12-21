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

package io.github.dsheirer.module.decode.tetrapol.channel;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.protocol.Protocol;
import java.util.Objects;

/**
 * TETRAPOL radio channel identified by its CHANNEL_ID (0 - 4095).  The relationship between the channel ID and the
 * downlink and uplink frequencies is network (project) dependent and isn't broadcast (PAS 0001-2 4.1, PAS 0001-3-2
 * 5.3.24), so the frequencies come from the user's channel map.
 *
 * The downlink scrambling code of the channel is carried with the channel so that a traffic channel decoder can be
 * started with it.
 */
public class TetrapolChannel implements IChannelDescriptor
{
    private final int mChannelId;
    private final int mScramblingCode;
    private final long mDownlinkFrequency;
    private final long mUplinkFrequency;

    /**
     * Constructs an instance
     * @param channelId of the channel
     * @param scramblingCode of the downlink, or -1 when not known
     * @param downlinkFrequency in Hertz, or 0 when not known
     * @param uplinkFrequency in Hertz, or 0 when not known
     */
    public TetrapolChannel(int channelId, int scramblingCode, long downlinkFrequency, long uplinkFrequency)
    {
        mChannelId = channelId;
        mScramblingCode = scramblingCode;
        mDownlinkFrequency = downlinkFrequency;
        mUplinkFrequency = uplinkFrequency;
    }

    /**
     * Creates a channel with the frequencies from the channel map
     * @param channelId of the channel
     * @param scramblingCode of the downlink, or -1 when not known
     * @param config with the channel map and channel plan, or null
     * @return channel, with zero frequencies when neither the channel map nor the channel plan have the channel
     */
    public static TetrapolChannel create(int channelId, int scramblingCode, DecodeConfigTetrapol config)
    {
        if(config == null)
        {
            return new TetrapolChannel(channelId, scramblingCode, 0, 0);
        }

        return new TetrapolChannel(channelId, scramblingCode, config.getDownlinkFrequency(channelId),
            config.getUplinkFrequency(channelId));
    }

    /**
     * Channel ID
     */
    public int getChannelId()
    {
        return mChannelId;
    }

    /**
     * Downlink scrambling code, or -1 when not known
     */
    public int getScramblingCode()
    {
        return mScramblingCode;
    }

    /**
     * Indicates if the channel map has the frequency of the channel
     */
    public boolean hasFrequency()
    {
        return mDownlinkFrequency > 0;
    }

    @Override
    public long getDownlinkFrequency()
    {
        return mDownlinkFrequency;
    }

    @Override
    public long getUplinkFrequency()
    {
        return mUplinkFrequency;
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
        return Protocol.TETRAPOL;
    }

    @Override
    public String toString()
    {
        return "CHAN:" + mChannelId + (mScramblingCode >= 0 ? " SCR:" + mScramblingCode : "");
    }

    /**
     * Channels are equal when they have the same channel ID: the scrambling code identifies the call on the channel.
     */
    @Override
    public boolean equals(Object o)
    {
        return o instanceof TetrapolChannel other && other.mChannelId == mChannelId;
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(mChannelId);
    }
}
