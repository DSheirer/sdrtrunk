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

package io.github.dsheirer.module.decode.aprs;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.config.DecodeConfigFMDemodulator;

/**
 * APRS decode configuration.  The default bandwidth is 25 kHz, since APRS channels use +/- 5 kHz deviation in most
 * regions.
 */
public class DecodeConfigAPRS extends DecodeConfigFMDemodulator
{
    public static final Bandwidth DEFAULT_APRS_BANDWIDTH = Bandwidth.BW_25_0;

    /**
     * Constructs an instance
     */
    public DecodeConfigAPRS()
    {
        setBandwidth(DEFAULT_APRS_BANDWIDTH);
    }

    /**
     * Sets the channel bandwidth.  A null or unsupported value sets the default, 25 kHz.
     */
    @Override
    public void setBandwidth(Bandwidth bandwidth)
    {
        super.setBandwidth(BANDWIDTHS.contains(bandwidth) ? bandwidth : DEFAULT_APRS_BANDWIDTH);
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.APRS;
    }
}
