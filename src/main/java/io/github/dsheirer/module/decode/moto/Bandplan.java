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

import io.github.dsheirer.module.decode.moto.type.BandplanType;

/**
 * Motorola Type II band plan: the channel numbers that are channels and the frequency of each.
 *
 * The command field of an outbound signalling word is a channel number when its value is a channel of the band plan,
 * and is a command when it is not, so the band plan decides how the control channel is parsed.
 *
 * A channel number of a band plan can have no frequency: the rebanded plan has none for channels 0x230 to 0x2CF.  A
 * call on such a channel is reported without a frequency, which indicates that the wrong band plan is configured.
 *
 * The channel ranges and frequencies are from OP25 tk_smartnet.py (boatbod/op25).
 */
public class Bandplan
{
    private static final long SPACING_800 = 25_000;
    private static final long SPACING_900 = 12_500;
    private static final long UPLINK_OFFSET_800 = -45_000_000;
    private static final long UPLINK_OFFSET_900 = -39_000_000;
    private static final int MAXIMUM_LOWER_CHANNEL_800_DOMESTIC = 0x2CF;
    private static final int MAXIMUM_CHANNEL_800_INTERNATIONAL = 0x2F7;
    private static final int MAXIMUM_CHANNEL_900 = 0x1DE;

    /**
     * Highest channel number of an other band trunking (OBT) system, exclusive.
     */
    private static final int MAXIMUM_CHANNEL_OBT = 760;
    private static final double HERTZ_PER_MEGAHERTZ = 1.0E6;
    private static final double HERTZ_PER_KILOHERTZ = 1.0E3;

    private final BandplanType mBandplanType;
    private final long mObtBaseFrequency;
    private final long mObtSpacing;
    private final int mObtOffset;

    /**
     * Constructs an instance
     * @param config with the band plan type and the other band trunking (OBT) values
     */
    public Bandplan(DecodeConfigMotorolaTypeII config)
    {
        this(config.getBandplanType(), config.getObtBaseFrequency(), config.getObtSpacing(), config.getObtOffset());
    }

    /**
     * Constructs an instance
     * @param bandplanType of the system
     * @param obtBaseFrequency in MHz of the channel number that is the offset, for other band trunking (OBT)
     * @param obtSpacing in kHz between channels, for OBT
     * @param obtOffset or lowest channel number, for OBT
     */
    public Bandplan(BandplanType bandplanType, double obtBaseFrequency, double obtSpacing, int obtOffset)
    {
        mBandplanType = bandplanType;
        mObtBaseFrequency = Math.round(obtBaseFrequency * HERTZ_PER_MEGAHERTZ);
        mObtSpacing = Math.round(obtSpacing * HERTZ_PER_KILOHERTZ);
        mObtOffset = obtOffset;
    }

    /**
     * Band plan type
     */
    public BandplanType getBandplanType()
    {
        return mBandplanType;
    }

    /**
     * Indicates if the value is a channel number of this band plan.
     * @param channel number, or the command field of an outbound signalling word
     */
    public boolean isChannel(int channel)
    {
        if(channel < 0)
        {
            return false;
        }

        switch(mBandplanType)
        {
            case EIGHT_HUNDRED_REBANDED:
            case EIGHT_HUNDRED_DOMESTIC:
            case EIGHT_HUNDRED_DOMESTIC_SPLINTER:
                return channel <= MAXIMUM_LOWER_CHANNEL_800_DOMESTIC || getUpper800Frequency(channel) > 0;
            case EIGHT_HUNDRED_INTERNATIONAL:
            case EIGHT_HUNDRED_INTERNATIONAL_SPLINTER:
                return channel <= MAXIMUM_CHANNEL_800_INTERNATIONAL;
            case NINE_HUNDRED:
                return channel <= MAXIMUM_CHANNEL_900;
            case OBT:
                return mObtOffset <= channel && channel < MAXIMUM_CHANNEL_OBT;
            default:
                return false;
        }
    }

    /**
     * Downlink (repeater transmit) frequency of a channel.
     * @param channel number
     * @return frequency in Hertz, or 0 when the value is not a channel number of this band plan or the band plan
     * has no frequency for it
     */
    public long getDownlinkFrequency(int channel)
    {
        if(channel < 0)
        {
            return 0;
        }

        switch(mBandplanType)
        {
            case EIGHT_HUNDRED_REBANDED:
                if(channel <= 0x1B7)
                {
                    return 851_012_500 + SPACING_800 * channel;
                }
                else if(channel <= 0x22F)
                {
                    return 851_025_000 + SPACING_800 * (channel - 0x1B8);
                }
                return getUpper800Frequency(channel);
            case EIGHT_HUNDRED_DOMESTIC:
                if(channel <= MAXIMUM_LOWER_CHANNEL_800_DOMESTIC)
                {
                    return 851_012_500 + SPACING_800 * channel;
                }
                return getUpper800Frequency(channel);
            case EIGHT_HUNDRED_DOMESTIC_SPLINTER:
                if(channel <= 0x257)
                {
                    return 851_000_000 + SPACING_800 * channel;
                }
                else if(channel <= MAXIMUM_LOWER_CHANNEL_800_DOMESTIC)
                {
                    return 866_012_500 + SPACING_800 * (channel - 0x258);
                }
                return getUpper800Frequency(channel);
            case EIGHT_HUNDRED_INTERNATIONAL:
                return channel <= MAXIMUM_CHANNEL_800_INTERNATIONAL ? 851_012_500 + SPACING_800 * channel : 0;
            case EIGHT_HUNDRED_INTERNATIONAL_SPLINTER:
                return channel <= MAXIMUM_CHANNEL_800_INTERNATIONAL ? 851_000_000 + SPACING_800 * channel : 0;
            case NINE_HUNDRED:
                return channel <= MAXIMUM_CHANNEL_900 ? 935_012_500 + SPACING_900 * channel : 0;
            case OBT:
                if(mObtSpacing > 0 && mObtOffset <= channel && channel < MAXIMUM_CHANNEL_OBT)
                {
                    return mObtBaseFrequency + mObtSpacing * (channel - mObtOffset);
                }
                return 0;
            default:
                return 0;
        }
    }

    /**
     * Frequency of a channel above the lower channel range, which is the same for the 800 MHz domestic band plans.
     * @param channel number
     * @return frequency in Hertz, or 0
     */
    private static long getUpper800Frequency(int channel)
    {
        if(0x2D0 <= channel && channel <= 0x2F7)
        {
            return 866_000_000 + SPACING_800 * (channel - 0x2D0);
        }
        else if(0x32F <= channel && channel <= 0x33F)
        {
            return 867_000_000 + SPACING_800 * (channel - 0x32F);
        }
        else if(0x3C1 <= channel && channel <= 0x3FE)
        {
            return 867_425_000 + SPACING_800 * (channel - 0x3C1);
        }
        else if(channel == 0x3BE)
        {
            return 868_975_000;
        }

        return 0;
    }

    /**
     * Uplink (repeater receive) frequency of a channel.
     * @param channel number
     * @return frequency in Hertz, or 0 when it is not known
     */
    public long getUplinkFrequency(int channel)
    {
        long downlink = getDownlinkFrequency(channel);

        if(downlink == 0)
        {
            return 0;
        }

        switch(mBandplanType)
        {
            case NINE_HUNDRED:
                return downlink + UPLINK_OFFSET_900;
            case OBT:
                //The usual offsets of the United States and Canada band plans.  VHF has no standard offset.
                if(380_000_000 <= downlink && downlink < 406_000_000)
                {
                    return downlink + 10_000_000;
                }
                else if(406_000_000 <= downlink && downlink < 420_000_000)
                {
                    return downlink + 9_000_000;
                }
                else if(450_000_000 <= downlink && downlink < 470_000_000)
                {
                    return downlink + 5_000_000;
                }
                else if(470_000_000 <= downlink && downlink < 512_000_000)
                {
                    return downlink + 3_000_000;
                }
                return 0;
            default:
                return downlink + UPLINK_OFFSET_800;
        }
    }
}
