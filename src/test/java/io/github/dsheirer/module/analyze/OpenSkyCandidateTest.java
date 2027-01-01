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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.opensky.OpenSkyTestSignal;
import io.github.dsheirer.module.decode.p25.hvd.HvdTestSignal;
import io.github.dsheirer.module.survey.SurveyFingerprint;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OpenSkyCandidateTest
{
    //Dibits in the test modulator's order (+inner, +outer, -inner, -outer).
    private static final String[] WINDOWS = {
        "c357daa8ece7adb0bae3f125b774cd4b", "a537bcce8a81cbd6dc85f743d112ab2d",
        "41d5f280c4cf859892cbd3a735f64fc9", "8d153e4c080349545e07df6bf93a8305"
    };

    //Four consecutive slots with a site broadcast, from a DART recording.  Two levels, 0 to 3, per digit.
    private static final String[] SITE_SLOTS = {
        "adc28db02e673ab112533cb96417c3a001989c0ef8a2dab0c2ad274c383fe66a1faf37" +
            "2140704d902714118a3e3eb12a978db17517e31088595ac90f4c9bc33a0eee5524d894",
        "adf28db42ac01275248dc91a3126c0c562e613eef8a2dab0c2ad274cf83fe66a1faf37" +
            "2140704d902714118a3e02b1283229e54176d7ef0de0e2ff788add8c9e76e5b8eaf8dc",
        "adc28db42ac0127d0d68308624bbd13c1d987c10767c04ef2473b9dc0046c4da1a4082" +
            "5dc19a2530992ac7af983eb6b74a506ca8ca3f0d55848714d2914602e7d33388f90549",
        "adf28db02e673ab93bb6c525718ad2597ee6f3f18fd5adc7b5da503ce5e23bf94a5825" +
            "c64201a45783b1d0679702bcf74a506ca8ca3fcd55848714d291460ee7d33388f90549"
    };

    //Two consecutive idle slots of a vehicle repeater, from a recording.  Two levels per digit.
    private static final String[] SOI_SLOTS = {
        "adc28de12a16d2b16c3133cf5f411e81145bf4321c463e542649c3ac2bac75f845ef5d" +
            "d6822d2e82bd5614a4ce3eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de12a16d2b16c31c3cf5f411e81145bf7f21c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b813aeb4884c2edbc31bcac95a9cdf084e0337d76c1de1ad"
    };

    @Test
    void reportsSystemAndSite()
    {
        String slots = String.join("", SITE_SLOTS);
        int[] levels = slots.repeat(3).chars().map(digit -> Character.digit(digit, 16))
            .flatMap(digit -> IntStream.of(digit >> 2, digit & 3)).toArray();
        ComplexSamples samples = OpenSkyTestSignal.modulate(levels, 50000, 300, 0.05);
        OpenSkyCandidate candidate = new OpenSkyCandidate();
        candidate.start(50000);
        candidate.receive(samples);
        CandidateResult result = candidate.getResult();
        candidate.stop();
        assertEquals("8010 JUP8", result.detailValues().get("Site"));
        assertEquals("32.9068, -96.6835", result.detailValues().get(ProtocolDetails.SITE_LOCATION));
        assertEquals("Harris", result.detailValues().get(ProtocolDetails.VENDOR));
        assertTrue(result.score() > 0.5, result.toString());
    }

    /** A network site doesn't have the mode, and an idle vehicle repeater has only the mode. */
    @Test
    void reportsSceneOfIncident()
    {
        assertNull(analyzeSlots(SITE_SLOTS).detailValues().get(OpenSkyCandidate.MODE));
        CandidateResult result = analyzeSlots(SOI_SLOTS);
        assertEquals(OpenSkyCandidate.SCENE_OF_INCIDENT, result.detailValues().get(OpenSkyCandidate.MODE));
        assertEquals("Harris", result.detailValues().get(ProtocolDetails.VENDOR));
        assertTrue(result.score() >= 0.95, result.toString());
    }

    private static CandidateResult analyzeSlots(String[] slots)
    {
        int[] levels = String.join("", slots).repeat(12 / slots.length).chars()
            .map(digit -> Character.digit(digit, 16)).flatMap(digit -> IntStream.of(digit >> 2, digit & 3)).toArray();
        OpenSkyCandidate candidate = new OpenSkyCandidate();
        candidate.start(50000);
        candidate.receive(OpenSkyTestSignal.modulate(levels, 50000, 300, 0.05));
        candidate.stop();
        return candidate.getResult();
    }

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
