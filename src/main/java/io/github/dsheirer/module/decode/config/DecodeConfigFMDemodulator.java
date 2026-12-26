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
package io.github.dsheirer.module.decode.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.EnumSet;

/**
 * Decode configuration for the decoders that use the FM demodulator module (LTR, LTR-Net, MPT-1327 and Passport), with
 * a choice of 12.5 or 25 kHz channel bandwidth.  The default is 12.5 kHz, which is what these decoders have always
 * used, so a configuration saved without a bandwidth is unchanged.
 */
public abstract class DecodeConfigFMDemodulator extends DecodeConfiguration
{
    public static final Bandwidth DEFAULT_BANDWIDTH = Bandwidth.BW_12_5;
    public static final EnumSet<Bandwidth> BANDWIDTHS = EnumSet.of(Bandwidth.BW_12_5, Bandwidth.BW_25_0);
    private Bandwidth mBandwidth = DEFAULT_BANDWIDTH;

    /**
     * Channel bandwidth
     */
    @JacksonXmlProperty(isAttribute = true, localName = "bandwidth")
    public Bandwidth getBandwidth()
    {
        return mBandwidth;
    }

    /**
     * Sets the channel bandwidth.  A null or unsupported value sets the default, 12.5 kHz.
     */
    public void setBandwidth(Bandwidth bandwidth)
    {
        mBandwidth = BANDWIDTHS.contains(bandwidth) ? bandwidth : DEFAULT_BANDWIDTH;
    }

    /**
     * Channel bandwidth for the FM demodulator module.
     * @return bandwidth in Hertz
     */
    @JsonIgnore
    public double getChannelBandwidth()
    {
        return mBandwidth.getValue();
    }

    /**
     * Source channel specification: the same as the NBFM decoder's at the same bandwidth.
     */
    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        if(mBandwidth == Bandwidth.BW_25_0)
        {
            return new ChannelSpecification(50000.0, 25000, 12500.0, 13500.0,
                FMDemodulatorModule.getChannelFilter(getChannelBandwidth()));
        }

        return new ChannelSpecification(25000.0, 12500, 6000.0, 7000.0,
            FMDemodulatorModule.getChannelFilter(getChannelBandwidth()));
    }
}
