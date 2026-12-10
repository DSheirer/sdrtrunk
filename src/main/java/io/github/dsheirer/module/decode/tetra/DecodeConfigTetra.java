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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.tetra.audio.TetraSpeechCodec;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * TETRA decoder configuration
 */
public class DecodeConfigTetra extends DecodeConfiguration
{
    private TetraMode mMode = TetraMode.TMO;
    private TetraSpeechCodec mSpeechCodec = TetraSpeechCodec.ACELP;
    private int mTrafficChannelPoolSize = TRAFFIC_CHANNEL_LIMIT_DEFAULT;
    private boolean mIgnoreDataCalls = false;
    private boolean mIgnoreEncryptedCalls = false;

    public DecodeConfigTetra()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRA;
    }

    /**
     * Trunked (base station downlink) or Direct Mode Operation
     */
    @JacksonXmlProperty(isAttribute = true, localName = "mode")
    public TetraMode getMode()
    {
        return mMode;
    }

    public void setMode(TetraMode mode)
    {
        mMode = mode != null ? mode : TetraMode.TMO;
    }

    /**
     * Speech codec used to decode the speech traffic channel audio
     */
    @JacksonXmlProperty(isAttribute = true, localName = "speechCodec")
    public TetraSpeechCodec getSpeechCodec()
    {
        return mSpeechCodec;
    }

    public void setSpeechCodec(TetraSpeechCodec speechCodec)
    {
        mSpeechCodec = speechCodec != null ? speechCodec : TetraSpeechCodec.ACELP;
    }

    /**
     * Maximum number of traffic carriers that can be followed at the same time.  A traffic channel decodes all four
     * timeslots of a carrier, so it can follow up to four calls.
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
     * Indicates if circuit mode data calls are not followed onto their traffic carrier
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
     * Indicates if encrypted calls are not followed onto their traffic carrier
     */
    @JacksonXmlProperty(isAttribute = true, localName = "ignore_encrypted_calls")
    public boolean isIgnoreEncryptedCalls()
    {
        return mIgnoreEncryptedCalls;
    }

    public void setIgnoreEncryptedCalls(boolean ignore)
    {
        mIgnoreEncryptedCalls = ignore;
    }

    @JsonIgnore
    @Override
    public int getTimeslotCount()
    {
        //A DMO carrier has two DM channels (A and B), each using two of the four timeslots
        return mMode == TetraMode.DMO ? 2 : 4;
    }

    @JsonIgnore
    @Override
    public int[] getTimeslots()
    {
        return new int[]{1, 2, 3, 4};
    }

    /**
     * Source channel specification for this decoder: 25 kHz channel
     */
    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return new ChannelSpecification(50000.0, 25000, 12000.0, 13000.0, TetraDecoder.getChannelFilter());
    }
}
