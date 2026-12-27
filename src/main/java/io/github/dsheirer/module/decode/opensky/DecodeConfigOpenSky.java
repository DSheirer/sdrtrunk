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
package io.github.dsheirer.module.decode.opensky;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfigJMBE;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * OpenSky configuration, for a 25 kHz channel with four timeslots.
 */
public class DecodeConfigOpenSky extends DecodeConfigJMBE
{
    static final ChannelSpecification.ChannelFilter FILTER = new ChannelSpecification.ChannelFilter(
        50000, 10000, 12500, rate -> ChannelFilterDesigner.designRemezLowPass((float)rate, 10000, 12500),
        rate -> rate > 25000);

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.OPENSKY;
    }

    @JsonIgnore
    @Override
    public int getTimeslotCount()
    {
        return OpenSkyMessage.TIMESLOTS;
    }

    @JsonIgnore
    @Override
    public int[] getTimeslots()
    {
        return new int[]{1, 2, 3, 4};
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return new ChannelSpecification(FILTER.sampleRate(), 25000, FILTER.passFrequency(), FILTER.stopFrequency(), FILTER);
    }
}
