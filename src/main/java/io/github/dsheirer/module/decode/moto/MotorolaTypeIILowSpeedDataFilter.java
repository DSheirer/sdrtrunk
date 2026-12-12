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

import io.github.dsheirer.audio.AbstractAudioFilter;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.design.FilterDesignException;
import io.github.dsheirer.dsp.filter.fir.FIRFilterSpecification;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.dsp.filter.fir.remez.RemezFIRFilterDesigner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * High-pass filter that removes the low-speed data from analog voice on a Motorola Type II traffic channel.
 *
 * A Type II analog traffic channel carries 150 baud data under the voice, with energy up to about 250 Hz, which is
 * heard as a buzz in the pauses between words.  This filter stops 250 Hz and below by about 55 dB and passes from
 * 350 Hz.
 */
public class MotorolaTypeIILowSpeedDataFilter extends AbstractAudioFilter
{
    private static final Logger LOGGER = LoggerFactory.getLogger(MotorolaTypeIILowSpeedDataFilter.class);
    private static float[] sCoefficients;

    static
    {
        FIRFilterSpecification specification = FIRFilterSpecification.highPassBuilder()
            .sampleRate(8000)
            .stopBandCutoff(250)
            .stopBandAmplitude(0.0)
            .stopBandRipple(0.0015)
            .passBandStart(350)
            .passBandAmplitude(1.0)
            .passBandRipple(0.01)
            .build();

        try
        {
            RemezFIRFilterDesigner designer = new RemezFIRFilterDesigner(specification);

            if(designer.isValid())
            {
                sCoefficients = designer.getImpulseResponse();
            }
        }
        catch(FilterDesignException fde)
        {
            LOGGER.error("Filter design error", fde);
        }
    }

    private final IRealFilter mFilter = FilterFactory.getRealFilter(sCoefficients);

    @Override
    public float[] filter(float[] audio)
    {
        return mFilter.filter(audio);
    }
}
