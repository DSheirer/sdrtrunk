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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.filter.fir.real.IRealFilter;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the TETRAPOL channel filter that a source (ie the overlap-save channelizer) can apply in place of the
 * decoder's baseband filter.
 */
public class TetrapolChannelFilterTest
{
    private static final String RECORDING = "D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav";

    @Test
    public void channelSpecificationHasChannelFilter()
    {
        ChannelSpecification specification = new DecodeConfigTetrapol().getChannelSpecification();
        assertTrue(specification.hasChannelFilter());
        ChannelSpecification.ChannelFilter filter = specification.getChannelFilter();
        assertEquals(50000.0, filter.sampleRate());
        assertTrue(filter.isUndecimated(filter.sampleRate()));
    }

    @Test
    public void undecimatedSampleRates()
    {
        ChannelSpecification.ChannelFilter filter = TetrapolDecoder.getChannelFilter();
        //4 to less than 10 samples per symbol are used without decimation
        assertTrue(filter.isUndecimated(32000.0));
        assertTrue(filter.isUndecimated(50000.0));
        assertTrue(filter.isUndecimated(79999.0));
        assertFalse(filter.isUndecimated(80000.0));
        assertFalse(filter.isUndecimated(100000.0));
        assertFalse(filter.isUndecimated(31999.0));
    }

    /**
     * Decodes the recording with the decoder's baseband filter, and again with the channel filter applied ahead of the
     * decoder (as the overlap-save channelizer does) and the decoder's filter skipped.  The decoder's filter and the
     * channel filter are the same filter, so the results are identical.
     */
    @Test
    public void sourceFilteredChannelDecodesTheSame() throws Exception
    {
        Assumptions.assumeTrue(new File(RECORDING).exists());
        int decoderFiltered = decode(false);
        int sourceFiltered = decode(true);
        assertTrue(decoderFiltered > 1000, "Valid frames: " + decoderFiltered);
        assertEquals(decoderFiltered, sourceFiltered);
    }

    private static int decode(boolean sourceFiltered) throws Exception
    {
        TetrapolDecoder decoder = new TetrapolDecoder(new DecodeConfigTetrapol());
        int[] valid = new int[1];
        decoder.setMessageListener(message -> {});
        decoder.start();
        decoder.getMessageFramer().setFrameListener(frame -> {
            if(frame.isValid())
            {
                valid[0]++;
            }
        });

        try(ComplexWaveSource source = new ComplexWaveSource(new File(RECORDING), false))
        {
            source.start();
            double sampleRate = source.getSampleRate();
            float[] taps = TetrapolDecoder.getChannelFilter().getTaps(sampleRate);
            IRealFilter filterI = FilterFactory.getRealFilter(taps);
            IRealFilter filterQ = FilterFactory.getRealFilter(taps);
            decoder.setSampleRate(sampleRate, sourceFiltered);

            source.setListener(buffer -> {
                Iterator<ComplexSamples> it = buffer.iterator();

                while(it.hasNext())
                {
                    ComplexSamples samples = it.next();

                    if(sourceFiltered)
                    {
                        samples = new ComplexSamples(filterI.filter(samples.i()), filterQ.filter(samples.q()),
                            samples.timestamp());
                    }

                    decoder.receive(samples);
                }
            });

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(IOException ioe)
        {
            //End of recording
        }

        decoder.dispose();
        return valid[0];
    }
}
