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

package io.github.dsheirer.module.decode.ysf;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfigJMBE;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * Yaesu System Fusion (YSF) decoder configuration.
 */
public class DecodeConfigYSF extends DecodeConfigJMBE
{
    public static final int SYMBOL_RATE = 4800;
    /**
     * 12.5 kHz channel.  The pass band covers wide deviation transmitters, which can exceed the specified +/-2700 Hz
     * outer symbol deviation (ie +/-4 kHz).
     */
    private static final ChannelSpecification CHANNEL = new ChannelSpecification(24000.0, 12500, 6250.0, 7500.0,
        YSFDecoder.getChannelFilter(24000.0, 6250.0, 7500.0));

    /**
     * Constructs an instance
     */
    public DecodeConfigYSF()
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
        return DecoderType.YSF;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return CHANNEL;
    }
}
