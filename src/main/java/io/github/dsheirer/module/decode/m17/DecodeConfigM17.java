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

package io.github.dsheirer.module.decode.m17;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * M17 decoder configuration.
 */
public class DecodeConfigM17 extends DecodeConfiguration
{
    public static final int SYMBOL_RATE = 4800;
    /**
     * 12.5 kHz channel.  The signal occupies 9 kHz and the pass band allows for the specified +/-1 kHz carrier error.
     */
    private static final ChannelSpecification CHANNEL = new ChannelSpecification(24000.0, 12500, 5500.0, 6750.0,
        M17Decoder.getChannelFilter(24000.0, 5500.0, 6750.0));

    /**
     * Constructs an instance
     */
    public DecodeConfigM17()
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
        return DecoderType.M17;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return CHANNEL;
    }
}
