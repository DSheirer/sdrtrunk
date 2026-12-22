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

package io.github.dsheirer.module.decode.moto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.moto.type.AnalogDeemphasis;
import io.github.dsheirer.module.decode.moto.type.NoiseReduction;
import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * Decode configuration for Motorola Type II (SmartNet/SmartZone) trunking systems.
 */
public class DecodeConfigMotorolaTypeII extends DecodeConfiguration
{
    public static final int CHANNEL_ROTATION_DELAY_MINIMUM_MS = 500;
    public static final int CHANNEL_ROTATION_DELAY_DEFAULT_MS = 500;
    public static final int CHANNEL_ROTATION_DELAY_MAXIMUM_MS = 2000;
    public static final int TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT = 4;
    public static final int TRAFFIC_CHANNEL_POOL_SIZE_MINIMUM = 1;
    public static final int TRAFFIC_CHANNEL_POOL_SIZE_MAXIMUM = 16;
    public static final AnalogDeemphasis ANALOG_DEEMPHASIS_DEFAULT = AnalogDeemphasis.US_150;
    public static final int SITE_ANY = 0;
    public static final int SITE_MAXIMUM = 64;
    public static final NoiseReduction NOISE_REDUCTION_DEFAULT = NoiseReduction.OFF;

    private BandplanType mBandplanType = BandplanType.EIGHT_HUNDRED_REBANDED;
    private double mObtBaseFrequency;
    private double mObtSpacing;
    private int mObtOffset;
    private int mTrafficChannelPoolSize = TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT;
    private AnalogDeemphasis mAnalogDeemphasis = ANALOG_DEEMPHASIS_DEFAULT;
    private int mSite = SITE_ANY;
    private NoiseReduction mNoiseReduction = NOISE_REDUCTION_DEFAULT;
    private boolean mDigitalVoice;

    /**
     * Constructs an instance
     */
    public DecodeConfigMotorolaTypeII()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public DecoderType getDecoderType()
    {
        return DecoderType.MOTOROLA_TYPE_II;
    }

    /**
     * Band plan of the system
     */
    @JacksonXmlProperty(isAttribute = false, localName = "bandplan_type")
    public BandplanType getBandplanType()
    {
        return mBandplanType;
    }

    public void setBandplanType(BandplanType bandplanType)
    {
        mBandplanType = bandplanType != null ? bandplanType : BandplanType.EIGHT_HUNDRED_REBANDED;
    }

    /**
     * Frequency, in MHz, of the lowest channel number of an other band trunking (OBT) system.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "obt_base_frequency")
    public double getObtBaseFrequency()
    {
        return mObtBaseFrequency;
    }

    public void setObtBaseFrequency(double obtBaseFrequency)
    {
        mObtBaseFrequency = obtBaseFrequency;
    }

    /**
     * Channel spacing, in kHz, of an other band trunking (OBT) system.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "obt_spacing")
    public double getObtSpacing()
    {
        return mObtSpacing;
    }

    public void setObtSpacing(double obtSpacing)
    {
        mObtSpacing = obtSpacing;
    }

    /**
     * Lowest channel number of an other band trunking (OBT) system, which is the channel at the base frequency.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "obt_offset")
    public int getObtOffset()
    {
        return mObtOffset;
    }

    public void setObtOffset(int obtOffset)
    {
        mObtOffset = obtOffset;
    }

    /**
     * Number of traffic channels that can follow calls at the same time
     */
    @JacksonXmlProperty(isAttribute = false, localName = "traffic_channel_pool_size")
    public int getTrafficChannelPoolSize()
    {
        return mTrafficChannelPoolSize;
    }

    public void setTrafficChannelPoolSize(int poolSize)
    {
        mTrafficChannelPoolSize = Math.clamp(poolSize, TRAFFIC_CHANNEL_POOL_SIZE_MINIMUM,
            TRAFFIC_CHANNEL_POOL_SIZE_MAXIMUM);
    }

    /**
     * Site number of the site that this channel is for, or SITE_ANY.  When it is set and the control channel
     * announces another site, as happens when a neighboring site uses the same control channel frequency and is the
     * one being received, the calls of that site are not followed.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "site")
    public int getSite()
    {
        return mSite;
    }

    public void setSite(int site)
    {
        mSite = Math.clamp(site, SITE_ANY, SITE_MAXIMUM);
    }

    /**
     * De-emphasis applied to analog voice on the traffic channels.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "analog_deemphasis")
    public AnalogDeemphasis getAnalogDeemphasis()
    {
        return mAnalogDeemphasis;
    }

    public void setAnalogDeemphasis(AnalogDeemphasis deemphasis)
    {
        mAnalogDeemphasis = deemphasis != null ? deemphasis : ANALOG_DEEMPHASIS_DEFAULT;
    }

    /**
     * Background noise reduction applied to analog voice on the traffic channels.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "noise_reduction")
    public NoiseReduction getNoiseReduction()
    {
        return mNoiseReduction;
    }

    public void setNoiseReduction(NoiseReduction noiseReduction)
    {
        mNoiseReduction = noiseReduction != null ? noiseReduction : NOISE_REDUCTION_DEFAULT;
    }

    /**
     * Indicates if this is the configuration of a traffic channel for a digital voice call, which is P25 Phase 1
     * (IMBE) voice.  The traffic channel manager sets this from the channel grant.  It is not a setting and is not
     * saved.
     */
    @JsonIgnore
    public boolean isDigitalVoice()
    {
        return mDigitalVoice;
    }

    @JsonIgnore
    public void setDigitalVoice(boolean digitalVoice)
    {
        mDigitalVoice = digitalVoice;
    }

    /**
     * Channel specification, without a channel filter (ChannelSpecification.getChannelFilter()), so a source that
     * filters each channel delivers this one unflagged and the decoder applies its own baseband filter.  The decoder's
     * automatic frequency control removes the carrier offset ahead of that filter, tracking up to 7 kHz, so a filter
     * applied by the source would sit off-center by the correction and can't stand in for the decoder's.
     */
    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        if(mDigitalVoice)
        {
            //Same rates as a P25 Phase 1 channel.  No channel filter is offered here either, so the P25 decoder
            //applies its own baseband filter.
            return new ChannelSpecification(24000.0, 12500, 5750.0, 6500.0);
        }

        return new ChannelSpecification(25000.0, 12500, 6000.0, 7000.0);
    }
}
