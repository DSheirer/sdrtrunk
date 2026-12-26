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
 * System information for this site or for an adjacent site.  Three words: the system ID in the address of the first;
 * command 0x320 with the site, band and features in the address of the second; and command 0x30B with a control
 * channel number in the low 10 bits of a 0x60xx address in the third.  The group flag of the third word indicates an
 * adjacent site.  Without it, the channel is an alternate control channel of this site.
 */
public class SystemInformation extends MotorolaTypeIIMessage
{
    private static final int SITE_SHIFT = 10;
    private static final int BAND_MASK = 0x380;
    private static final int BAND_SHIFT = 7;
    private static final int FEATURES_MASK = 0x3F;
    private static final int CHANNEL_MASK = 0x3FF;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the system ID
     * @param second word, with the site, band and features
     * @param third word, with the channel number
     */
    public SystemInformation(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second,
                             OutboundSignallingWord third)
    {
        super(timestamp, first, second, third);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.SYSTEM_INFORMATION;
    }

    /**
     * System ID
     */
    public int getSystem()
    {
        return getWord(0).getAddress();
    }

    /**
     * Indicates if this message describes an adjacent site and not this site.
     */
    public boolean isAdjacentSite()
    {
        return getWord(2).isGroup();
    }

    /**
     * Site number.  The site is sent counting from 0 and is referred to counting from 1.
     */
    public int getSite()
    {
        return (getWord(1).getAddress() >> SITE_SHIFT) + 1;
    }

    /**
     * Frequency band value
     */
    public int getBand()
    {
        return (getWord(1).getAddress() & BAND_MASK) >> BAND_SHIFT;
    }

    /**
     * Feature flags of the site
     */
    public int getFeatures()
    {
        return getWord(1).getAddress() & FEATURES_MASK;
    }

    /**
     * Control channel number
     */
    public int getChannelNumber()
    {
        return getWord(2).getAddress() & CHANNEL_MASK;
    }

    @Override
    public String toString()
    {
        return new StringBuilder(isAdjacentSite() ? "ADJACENT SITE" : "SYSTEM INFORMATION")
            .append(" SYSTEM:").append(formatSystem(getSystem())).append(" SITE:").append(getSite())
            .append(" BAND:").append(getBand()).append(" FEATURES:").append(String.format("%02X", getFeatures()))
            .append(" CONTROL CHAN:").append(getChannelNumber()).toString();
    }
}
