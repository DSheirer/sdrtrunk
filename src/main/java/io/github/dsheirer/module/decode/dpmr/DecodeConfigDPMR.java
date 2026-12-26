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

package io.github.dsheirer.module.decode.dpmr;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfigJMBE;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * dPMR (ETSI TS 102 658) decoder configuration: 6.25 kHz channels with 2400 symbols per second 4FSK.
 */
public class DecodeConfigDPMR extends DecodeConfigJMBE
{
    public static final int SYMBOL_RATE = 2400;
    private static final ChannelSpecification CHANNEL = new ChannelSpecification(12000.0, 6250, 2800.0, 3400.0,
        DPMRDecoder.getChannelFilter(12000.0, 2800.0, 3400.0));

    /**
     * Constructs an instance
     */
    public DecodeConfigDPMR()
    {
    }

    @Override
    public int getBitRate()
    {
        return SYMBOL_RATE * 2;
    }

    @JsonIgnore
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DPMR;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return CHANNEL;
    }
}
