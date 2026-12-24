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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.p25.hvd.HvdTestSignal;
import io.github.dsheirer.module.survey.SurveyFingerprint;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OpenSkyCandidateTest
{
    //Dibits in the test modulator's order (+inner, +outer, -inner, -outer).
    private static final String[] WINDOWS = {
        "c357daa8ece7adb0bae3f125b774cd4b", "a537bcce8a81cbd6dc85f743d112ab2d",
        "41d5f280c4cf859892cbd3a735f64fc9", "8d153e4c080349545e07df6bf93a8305"
    };

    @Test
    void registeredForAnalysis()
    {
        assertTrue(CandidateFactory.create().stream().anyMatch(OpenSkyCandidate.class::isInstance));
    }

    @Test
    void detectsRepeatedIdleAcrossBuffers()
    {
        for(String window: WINDOWS)
        {
            for(int rate: new int[]{25000, 48000, 50000})
            {
                String slot = HvdTestSignal.randomHex(108, new Random(3)) + window;
                CandidateResult result = analyze(slot.repeat(9), rate, 9600, rate == 48000);
                assertEquals("OpenSky", result.name());
                assertTrue(result.score() >= 0.95, result.toString());
                assertTrue(result.validMessages() <= 8);
                assertEquals("Harris", result.detailValues().get(ProtocolDetails.VENDOR));
                assertEquals(25000, SurveyFingerprint.getChannelBandwidth(result.name()));
                assertEquals("Trunked", SurveyFingerprint.getDefaultChannelType(result.name()));
            }
        }
    }

    @Test
    void detectsMarkersWithChangingPayloads()
    {
        Random random = new Random(7);
        StringBuilder signal = new StringBuilder();
        for(int slot = 0; slot < 12; slot++)
        {
            signal.append(slot % 2 == 0 ? "019f0d87f12" : "01970d86f01");
            signal.append(HvdTestSignal.randomHex(129, random));
        }
        assertEquals(0, analyze(signal.substring(0, 280), 50000, 9600, false).score());
        assertTrue(analyze(signal.toString(), 50000, 9600, false).score() >= 0.95);
        assertTrue(analyze(signal.toString(), 25000, 9600, true).score() >= 0.95);
        assertEquals(0, analyze(("019f0d87f12" + "0".repeat(133)).repeat(12), 50000, 9600, false).score());
    }

    @Test
    void requiresPatternAndCadence()
    {
        String slot = "0".repeat(108) + WINDOWS[0];
        assertEquals(0, analyze(slot, 50000, 9600, false).score());
        assertEquals(0, analyze((slot + "0000").repeat(12), 50000, 9600, false).score());
        assertEquals(0, analyze(slot.repeat(12), 50000, 4800, false).score());
        assertEquals(0, analyze(HvdTestSignal.randomFrames(12, 9), 50000, 9600, false).score());
        assertEquals(0, analyze(HvdTestSignal.randomHex(140, new Random(1)).repeat(25), 50000, 9600, false).score());
    }

    private static CandidateResult analyze(String hex, int rate, int baud, boolean inverted)
    {
        OpenSkyCandidate candidate = new OpenSkyCandidate();
        candidate.start(rate);
        ComplexSamples samples = HvdTestSignal.modulate(hex, rate, baud, 320, 0.04);
        if(inverted)
        {
            for(int x = 0; x < samples.q().length; x++)
            {
                samples.q()[x] *= -1;
            }
        }
        for(int x = 0; x < samples.i().length; x += 317)
        {
            int end = Math.min(samples.i().length, x + 317);
            candidate.receive(new ComplexSamples(Arrays.copyOfRange(samples.i(), x, end),
                Arrays.copyOfRange(samples.q(), x, end), 0));
        }
        candidate.stop();
        assertTrue(candidate.isRunning());
        return candidate.getResult();
    }
}
