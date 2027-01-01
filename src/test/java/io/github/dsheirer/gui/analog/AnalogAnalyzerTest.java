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
package io.github.dsheirer.gui.analog;

import io.github.dsheirer.module.decode.analog.AnalogModulation;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Analog modulation measurements of synthetic FM and AM channels with known modulation.
 */
public class AnalogAnalyzerTest
{
    private static final double SAMPLE_RATE = 25000.0;
    private static final double BANDWIDTH = 12500.0;
    private static final int BUFFER = 1024;
    private static final double SECONDS = 3.0;

    /**
     * Snapshots from the analyzer for a channel signal, in decoder sized buffers.
     */
    private static List<AnalogAnalyzer.Snapshot> analyze(AnalogModulation modulation, float[][] signal,
                                                         boolean squelched)
    {
        List<AnalogAnalyzer.Snapshot> snapshots = new ArrayList<>();
        AnalogAnalyzer analyzer = new AnalogAnalyzer(snapshots::add);

        for(int offset = 0; offset + BUFFER <= signal[0].length; offset += BUFFER)
        {
            float[] i = new float[BUFFER];
            float[] q = new float[BUFFER];
            System.arraycopy(signal[0], offset, i, 0, BUFFER);
            System.arraycopy(signal[1], offset, q, 0, BUFFER);
            analyzer.receive(modulation, SAMPLE_RATE, BANDWIDTH, i, q, squelched);
        }

        return snapshots;
    }

    /**
     * FM channel: carrier offset plus the instantaneous frequency modulation in Hertz at time t.
     */
    private static float[][] fm(double offset, DoubleUnaryOperator modulation)
    {
        int length = (int)(SECONDS * SAMPLE_RATE);
        float[][] signal = new float[2][length];
        double phase = 0.0;

        for(int n = 0; n < length; n++)
        {
            phase += 2.0 * Math.PI * (offset + modulation.applyAsDouble(n / SAMPLE_RATE)) / SAMPLE_RATE;
            signal[0][n] = (float)(0.5 * Math.cos(phase));
            signal[1][n] = (float)(0.5 * Math.sin(phase));
        }

        return signal;
    }

    private static double sine(double hz, double t)
    {
        return Math.sin(2.0 * Math.PI * hz * t);
    }

    private static AnalogAnalyzer.Snapshot last(List<AnalogAnalyzer.Snapshot> snapshots)
    {
        assertFalse(snapshots.isEmpty(), "No snapshots");
        return snapshots.getLast();
    }

    @Test
    public void fmToneVoiceAndCarrier()
    {
        //123.0 Hz CTCSS at 600 Hz deviation and a 1 kHz tone at 2 kHz, 300 Hz off frequency
        AnalogAnalyzer.Snapshot s = last(analyze(AnalogModulation.FM,
                fm(300.0, t -> 600.0 * sine(123.0, t) + 2000.0 * sine(1000.0, t)), false));
        System.out.println(s);
        assertTrue(s.open());
        assertEquals(2500.0, s.nominal(), 1e-9);
        assertEquals(300.0, s.carrierError(), 0.5, "carrier");
        assertEquals(123.0, s.toneFrequency(), 0.1, "tone frequency");
        assertEquals(CTCSSCode.TONE_1230, s.toneCode(), "tone code");
        assertEquals(600.0, s.toneAmplitude(), 18.0, "tone deviation");
        assertEquals(1000.0, s.audioFrequency(), 0.5, "audio frequency");
        assertEquals(2600.0, s.peakPositive(), 2600.0 * 0.03, "peak +");
        assertEquals(-2600.0, s.peakNegative(), 2600.0 * 0.03, "peak -");
        assertEquals(Math.sqrt((600.0 * 600.0 + 2000.0 * 2000.0) / 2.0), s.rms(), 1476.6 * 0.03, "rms");
        assertEquals(0.0, s.levelVariation(), 0.5, "steady level");
        assertEquals(20.0 * Math.log10(0.5), s.level(), 0.1, "level");
        assertNull(s.dcsCode());
    }

    @Test
    public void toneFrequencyIsMeasuredNotSnapped()
    {
        //0.4 Hz above the standard 123.0 Hz tone: the measurement shows the offset, and the nearest tone is 123.0
        AnalogAnalyzer.Snapshot s = last(analyze(AnalogModulation.FM, fm(0.0, t -> 500.0 * sine(123.4, t)), false));
        assertEquals(123.4, s.toneFrequency(), 0.1, "tone frequency");
        assertEquals(123.0f, s.toneCode().getFrequency(), 1e-3, "nearest tone");
        assertTrue(Double.isNaN(s.audioFrequency()), "no audio tone");
    }

    @Test
    public void dcsCodeIsDetected()
    {
        //DCS 023 as NRZ at 134.4 baud, 500 Hz deviation, most significant bit first
        int word = DCSCode.N023.getValue();
        AnalogAnalyzer.Snapshot s = last(analyze(AnalogModulation.FM, fm(0.0, t -> {
            int bit = (int)(t * 134.4) % 23;
            return ((word >> (22 - bit)) & 1) == 1 ? 500.0 : -500.0;
        }), false));
        assertEquals(DCSCode.N023, s.dcsCode());
    }

    @Test
    public void amDepthAndCarrier()
    {
        //1 kHz at 80% modulation, 200 Hz off frequency
        int length = (int)(SECONDS * SAMPLE_RATE);
        float[][] signal = new float[2][length];

        for(int n = 0; n < length; n++)
        {
            double t = n / SAMPLE_RATE;
            double envelope = 0.25 * (1.0 + 0.8 * sine(1000.0, t));
            signal[0][n] = (float)(envelope * Math.cos(2.0 * Math.PI * 200.0 * t));
            signal[1][n] = (float)(envelope * Math.sin(2.0 * Math.PI * 200.0 * t));
        }

        AnalogAnalyzer.Snapshot s = last(analyze(AnalogModulation.AM, signal, false));
        System.out.println(s);
        assertEquals(100.0, s.nominal(), 1e-9);
        assertEquals(200.0, s.carrierError(), 0.5, "carrier");
        assertEquals(80.0, s.peakPositive(), 2.0, "depth +");
        assertEquals(-80.0, s.peakNegative(), 2.0, "depth -");
        assertEquals(80.0 / Math.sqrt(2.0), s.rms(), 1.5, "rms depth");
        assertEquals(1000.0, s.audioFrequency(), 0.5, "audio frequency");
        assertTrue(Double.isNaN(s.levelVariation()));
    }

    @Test
    public void peaksAreInterpolatedBetweenSamples()
    {
        //A 1 kHz tone at 8 kHz sampled 22.5 degrees off its peaks: the largest sample is cos(22.5) = 92.4% of the peak
        double[] signal = new double[800];

        for(int n = 0; n < signal.length; n++)
        {
            signal[n] = Math.sin(2.0 * Math.PI * (1000.0 * n / 8000.0 + 1.0 / 16.0));
        }

        assertEquals(1.0, AnalogAnalyzer.peak(signal, 1.0), 0.005);
        assertEquals(1.0, AnalogAnalyzer.peak(signal, -1.0), 0.005);
    }

    @Test
    public void nothingIsMeasuredWhileSquelched()
    {
        List<AnalogAnalyzer.Snapshot> snapshots = analyze(AnalogModulation.FM, fm(0.0, t -> 1000.0 * sine(1000.0, t)),
                true);
        assertFalse(snapshots.isEmpty());

        for(AnalogAnalyzer.Snapshot s : snapshots)
        {
            assertFalse(s.open());
            assertTrue(Double.isNaN(s.peakPositive()));
        }
    }
}
