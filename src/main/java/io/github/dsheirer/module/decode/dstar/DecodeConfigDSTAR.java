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

package io.github.dsheirer.module.decode.dstar;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * D-STAR digital voice (DV) decoder configuration.
 */
public class DecodeConfigDSTAR extends DecodeConfiguration
{
    public static final int SYMBOL_RATE = 4800;
    /**
     * GMSK with BT 0.5 has 99% of its power within +/- 2.5 kHz of the carrier.  The pass band adds 1 kHz for the
     * carrier offset between the transmitter and the tuner.
     */
    private static final double PASS_FREQUENCY = 3500.0;
    private static final double STOP_FREQUENCY = 5000.0;
    private static final ChannelSpecification CHANNEL = new ChannelSpecification(24000.0, 12500, PASS_FREQUENCY,
        STOP_FREQUENCY, DSTARDecoder.getChannelFilter(24000.0, PASS_FREQUENCY, STOP_FREQUENCY));

    /**
     * Constructs an instance
     */
    public DecodeConfigDSTAR()
    {
    }

    @JsonIgnore
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DSTAR;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return CHANNEL;
    }
}
