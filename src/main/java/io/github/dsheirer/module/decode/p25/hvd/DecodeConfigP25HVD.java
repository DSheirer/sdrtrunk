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

package io.github.dsheirer.module.decode.p25.hvd;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.dsp.filter.ChannelFilterDesigner;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.config.WithCallTimeout;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * P25 HVD configuration. The frame has four payload slots that look like TDMA timeslots, but this is a single timeslot
 * channel until more is known about the payload.
 */
public class DecodeConfigP25HVD extends DecodeConfiguration implements WithCallTimeout
{
    /** An HVD carrier is continuous, so a traffic channel without messages for this long has no HVD on it. */
    private static final int CALL_TIMEOUT_SECONDS = 5;
    static final ChannelSpecification.ChannelFilter FILTER = new ChannelSpecification.ChannelFilter(
        50000, 10000, 12500, rate -> ChannelFilterDesigner.designRemezLowPass((float)rate, 10000, 12500),
        rate -> rate > 25000);

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.P25_HVD;
    }

    /** Time without decoded HVD messages before a traffic channel shuts down */
    @JsonIgnore
    @Override
    public int getCallTimeoutSeconds()
    {
        return CALL_TIMEOUT_SECONDS;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return new ChannelSpecification(FILTER.sampleRate(), 25000, FILTER.passFrequency(), FILTER.stopFrequency(), FILTER);
    }
}
