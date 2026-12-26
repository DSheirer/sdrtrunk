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

package io.github.dsheirer.module.decode.tetrapol;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.ArrayList;
import java.util.List;

/**
 * TETRAPOL decoder configuration
 */
public class DecodeConfigTetrapol extends DecodeConfiguration
{
    public static final int SYMBOL_RATE = 8000;
    public static final int SCRAMBLING_CODE_AUTOMATIC = -1;
    public static final int MAX_CHANNEL_ID = 4095;
    public static final double CHANNEL_PASS_FREQUENCY = 5000.0;
    public static final double CHANNEL_STOP_FREQUENCY = 6500.0;

    private Band mBand;
    private Polarity mPolarity = Polarity.DOWNLINK;
    private int mScramblingCode = SCRAMBLING_CODE_AUTOMATIC;
    private int mTrafficChannelPoolSize = TRAFFIC_CHANNEL_LIMIT_DEFAULT;
    private boolean mIgnoreDataCalls = false;
    private boolean mDataChannel;
    private List<ChannelFrequency> mChannelMap = new ArrayList<>();
    private int mChannelSpacing;
    private int mReferenceChannelId;
    private long mReferenceFrequency;

    /**
     * Constructs an instance
     */
    public DecodeConfigTetrapol()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRAPOL;
    }

    @Override
    public int getBitRate()
    {
        return SYMBOL_RATE;
    }

    /**
     * Radio air interface band (VHF or UHF), or null to select the band automatically from the channel frequency.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "band")
    public Band getBand()
    {
        return mBand;
    }

    public void setBand(Band band)
    {
        mBand = band;
    }

    /**
     * Signal polarity: downlink / direct mode (the default, spectrally inverted), uplink (not inverted) or automatic
     * detection.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "polarity")
    public Polarity getPolarity()
    {
        return mPolarity;
    }

    public void setPolarity(Polarity polarity)
    {
        mPolarity = polarity != null ? polarity : Polarity.DOWNLINK;
    }

    /**
     * Scrambling code (SCR 0 - 127) of the channel, or -1 to detect it automatically.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "scrambling_code")
    public int getScramblingCode()
    {
        return mScramblingCode;
    }

    public void setScramblingCode(int scramblingCode)
    {
        mScramblingCode = (scramblingCode >= 0 && scramblingCode <= 127) ? scramblingCode : SCRAMBLING_CODE_AUTOMATIC;
    }

    /**
     * Indicates if the scrambling code is detected automatically.
     */
    @JsonIgnore
    public boolean isAutomaticScramblingCode()
    {
        return mScramblingCode == SCRAMBLING_CODE_AUTOMATIC;
    }

    /**
     * Maximum number of traffic channels that a control channel can follow at the same time.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "traffic_channel_pool_size")
    public int getTrafficChannelPoolSize()
    {
        return mTrafficChannelPoolSize;
    }

    public void setTrafficChannelPoolSize(int size)
    {
        mTrafficChannelPoolSize = size;
    }

    /**
     * Indicates if data channels (the dedicated data channels announced by the control channel) are not followed.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "ignore_data_calls")
    public boolean isIgnoreDataCalls()
    {
        return mIgnoreDataCalls;
    }

    public void setIgnoreDataCalls(boolean ignore)
    {
        mIgnoreDataCalls = ignore;
    }

    /**
     * Indicates if this is the configuration of a traffic channel for a dedicated data channel, which the decoder
     * keeps while it decodes the channel instead of tearing it down when there is no voice call.  Not saved: set on
     * the traffic channel configurations that a control channel creates.
     */
    @JsonIgnore
    public boolean isDataChannel()
    {
        return mDataChannel;
    }

    public void setDataChannel(boolean dataChannel)
    {
        mDataChannel = dataChannel;
    }

    /**
     * Channel map of CHANNEL_ID (0 - 4095) to the downlink and uplink frequencies, which the network doesn't
     * broadcast, for following the traffic channels of a control channel.
     */
    @JacksonXmlProperty(localName = "channelMap")
    public List<ChannelFrequency> getChannelMap()
    {
        return mChannelMap;
    }

    public void setChannelMap(List<ChannelFrequency> channelMap)
    {
        mChannelMap = channelMap != null ? channelMap : new ArrayList<>();
    }

    /**
     * Channel plan spacing in Hertz (10 kHz, 12.5 kHz or 6.25 kHz, PAS 0001-2 4.1), or 0 when the channel plan isn't
     * used.  With a channel plan, the downlink frequency of a channel ID is the reference frequency plus the spacing
     * times the difference between the channel ID and the reference channel ID.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "channel_spacing")
    public int getChannelSpacing()
    {
        return mChannelSpacing;
    }

    public void setChannelSpacing(int channelSpacing)
    {
        mChannelSpacing = Math.max(0, channelSpacing);
    }

    /**
     * Channel ID of the channel plan's reference frequency: 0 when the reference is the base frequency of the plan,
     * or any channel with a known frequency.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "reference_channel_id")
    public int getReferenceChannelId()
    {
        return mReferenceChannelId;
    }

    public void setReferenceChannelId(int referenceChannelId)
    {
        mReferenceChannelId = Math.clamp(referenceChannelId, 0, MAX_CHANNEL_ID);
    }

    /**
     * Downlink frequency in Hertz of the channel plan's reference channel ID, or 0 when not configured.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "reference_frequency")
    public long getReferenceFrequency()
    {
        return mReferenceFrequency;
    }

    public void setReferenceFrequency(long referenceFrequency)
    {
        mReferenceFrequency = Math.max(0, referenceFrequency);
    }

    /**
     * Indicates if the channel plan is configured: a spacing and a reference frequency.
     */
    @JsonIgnore
    public boolean hasChannelPlan()
    {
        return mChannelSpacing > 0 && mReferenceFrequency > 0;
    }

    /**
     * Downlink frequency of the channel ID: the channel map entry when the map has the channel, otherwise the
     * channel plan frequency.
     * @param channelId 0 - 4095
     * @return frequency in Hertz, or 0 when neither the channel map nor the channel plan provide it
     */
    @JsonIgnore
    public long getDownlinkFrequency(int channelId)
    {
        for(ChannelFrequency channelFrequency : mChannelMap)
        {
            if(channelFrequency.getChannel() == channelId && channelFrequency.getDownlink() > 0)
            {
                return channelFrequency.getDownlink();
            }
        }

        if(hasChannelPlan())
        {
            long frequency = mReferenceFrequency + (long)(channelId - mReferenceChannelId) * mChannelSpacing;
            return frequency > 0 ? frequency : 0;
        }

        return 0;
    }

    /**
     * Uplink frequency of the channel ID from the channel map, or 0 when the map doesn't have it.  The channel plan
     * covers the downlink only, since the duplex spacing is project dependent.
     */
    @JsonIgnore
    public long getUplinkFrequency(int channelId)
    {
        for(ChannelFrequency channelFrequency : mChannelMap)
        {
            if(channelFrequency.getChannel() == channelId)
            {
                return channelFrequency.getUplink();
            }
        }

        return 0;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        //The channel filter lets the overlap-save channelizer apply the baseband filter, which the decoder then skips
        return new ChannelSpecification(50000.0, 12500, CHANNEL_PASS_FREQUENCY, CHANNEL_STOP_FREQUENCY,
            TetrapolDecoder.getChannelFilter());
    }
}
