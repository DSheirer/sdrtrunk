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
package io.github.dsheirer.module.decode.analog;

import io.github.dsheirer.gui.analog.AnalogAnalyzer;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport.DecoderUnderTest;
import io.github.dsheirer.module.decode.am.AMDecoder;
import io.github.dsheirer.module.decode.am.DecodeConfigAM;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoder;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.floats;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.of;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The NBFM and AM decoders provide their channel samples to the modulation analysis without changing decoding, and
 * the analysis measures known modulation through the decoders' channel filters.
 */
public class AnalogSampleTapTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final double SECONDS = 4.0;

    /**
     * FM: 100.0 Hz CTCSS at 500 Hz deviation and a 1 kHz tone at 1500 Hz, 250 Hz off frequency
     */
    private static float[][] fmSignal()
    {
        int length = (int)(SECONDS * SAMPLE_RATE);
        float[][] signal = new float[2][length];
        double phase = 0.0;

        for(int n = 0; n < length; n++)
        {
            double t = n / SAMPLE_RATE;
            double frequency = 250.0 + 500.0 * Math.sin(2.0 * Math.PI * 100.0 * t) +
                    1500.0 * Math.sin(2.0 * Math.PI * 1000.0 * t);
            phase += 2.0 * Math.PI * frequency / SAMPLE_RATE;
            signal[0][n] = (float)(0.5 * Math.cos(phase));
            signal[1][n] = (float)(0.5 * Math.sin(phase));
        }

        return signal;
    }

    /**
     * AM: a 1 kHz tone at 60% modulation, 150 Hz off frequency
     */
    private static float[][] amSignal()
    {
        int length = (int)(SECONDS * SAMPLE_RATE);
        float[][] signal = new float[2][length];

        for(int n = 0; n < length; n++)
        {
            double t = n / SAMPLE_RATE;
            double envelope = 0.3 * (1.0 + 0.6 * Math.sin(2.0 * Math.PI * 1000.0 * t));
            signal[0][n] = (float)(envelope * Math.cos(2.0 * Math.PI * 150.0 * t));
            signal[1][n] = (float)(envelope * Math.sin(2.0 * Math.PI * 150.0 * t));
        }

        return signal;
    }

    private static Function<List<String>, DecoderUnderTest> nbfm(IAnalogSampleListener listener)
    {
        return output -> {
            DecodeConfigNBFM config = new DecodeConfigNBFM();
            config.setBandwidth(Bandwidth.BW_12_5);
            NBFMDecoder decoder = new NBFMDecoder(config);
            decoder.setBufferListener(audio -> output.add(floats("A", audio)));
            decoder.setDecoderStateListener(event -> output.add("S" + event.getEvent() + " " + event.getState()));

            if(listener != null)
            {
                decoder.setAnalogSampleListener(listener);
            }

            decoder.start();
            return of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
        };
    }

    private static Function<List<String>, DecoderUnderTest> am(IAnalogSampleListener listener)
    {
        return output -> {
            DecodeConfigAM config = new DecodeConfigAM();
            config.setBandwidth(Bandwidth.BW_8_33);
            AMDecoder decoder = new AMDecoder(config);
            decoder.setBufferListener(audio -> output.add(floats("A", audio)));
            decoder.setDecoderStateListener(event -> output.add("S" + event.getEvent() + " " + event.getState()));

            if(listener != null)
            {
                decoder.setAnalogSampleListener(listener);
            }

            decoder.start();
            return of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
        };
    }

    /**
     * Runs the signal through a decoder without and with the analysis, checks that the decoder's output is the same,
     * and returns the last snapshot of the analysis.
     */
    private static AnalogAnalyzer.Snapshot analyze(String label,
                                                   Function<IAnalogSampleListener, Function<List<String>,
                                                           DecoderUnderTest>> factory, float[][] signal)
    {
        List<String> without = ChannelFilterTestSupport.run(factory.apply(null), signal, SAMPLE_RATE, false, null);
        List<AnalogAnalyzer.Snapshot> snapshots = new ArrayList<>();
        List<String> with = ChannelFilterTestSupport.run(factory.apply(new AnalogAnalyzer(snapshots::add)), signal,
                SAMPLE_RATE, false, null);
        assertTrue(without.stream().anyMatch(item -> item.startsWith("A")), label + ": audio");
        ChannelFilterTestSupport.assertSame(label + ": decoding with the analysis", without, with);
        assertFalse(snapshots.isEmpty(), label + ": no snapshots");
        AnalogAnalyzer.Snapshot snapshot = snapshots.getLast();
        System.out.println(label + ": " + snapshot);
        assertTrue(snapshot.open(), label + ": squelch open");
        return snapshot;
    }

    @Test
    public void nbfmMeasurements()
    {
        AnalogAnalyzer.Snapshot s = analyze("NBFM", AnalogSampleTapTest::nbfm, fmSignal());
        assertEquals(AnalogModulation.FM, s.modulation());
        assertEquals(2500.0, s.nominal(), 1e-9);
        assertEquals(250.0, s.carrierError(), 0.5, "carrier");
        assertEquals(100.0, s.toneFrequency(), 0.1, "tone");
        assertEquals(CTCSSCode.TONE_1000, s.toneCode(), "tone code");
        assertEquals(500.0, s.toneAmplitude(), 25.0, "tone deviation");
        assertEquals(1000.0, s.audioFrequency(), 0.5, "audio frequency");
        assertEquals(2000.0, s.peakPositive(), 100.0, "peak +");
        assertEquals(-2000.0, s.peakNegative(), 100.0, "peak -");
    }

    @Test
    public void amMeasurements()
    {
        AnalogAnalyzer.Snapshot s = analyze("AM", AnalogSampleTapTest::am, amSignal());
        assertEquals(AnalogModulation.AM, s.modulation());
        assertEquals(150.0, s.carrierError(), 0.5, "carrier");
        assertEquals(60.0, s.peakPositive(), 3.0, "depth +");
        assertEquals(-60.0, s.peakNegative(), 3.0, "depth -");
        assertEquals(1000.0, s.audioFrequency(), 0.5, "audio frequency");
    }
}
