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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.p25.hvd.HvdTestSignal;
import io.github.dsheirer.module.survey.SurveyFingerprint;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class HvdSmrCandidateTest
{
    private static final int BUSY_FRAMES = 12;

    @Test
    void recognizesABusyChannel()
    {
        for(int rate: new int[]{25000, 48000, 50000})
        {
            //Start part way through a frame
            CandidateResult result = analyze(HvdTestSignal.randomFrames(BUSY_FRAMES, 1).substring(100), rate, 9600, 0.08);
            assertEquals("P25 HVD-SMR", result.name());
            assertEquals(BUSY_FRAMES - 2, result.validMessages());
            assertEquals("Harris", result.detailValues().get(ProtocolDetails.VENDOR));
            assertTrue(result.score() >= 0.95, result.toString());
            assertEquals(25000, SurveyFingerprint.getChannelBandwidth(result.name()));
            assertNotNull(CandidateFactory.createDecodeConfiguration(result.name()));
        }
    }

    @Test
    void recognizesAnIdleChannel()
    {
        String slot = HvdTestSignal.randomHex(69, new Random(2));
        String idle = (HvdTestSignal.SYNC + slot.repeat(4)).repeat(BUSY_FRAMES);
        assertEquals(BUSY_FRAMES - 1, analyze(idle, 50000, 9600, 0.08).validMessages());
    }

    @Test
    void toleratesAMissedSync()
    {
        String frames = HvdTestSignal.randomFrames(3, 3);
        String hex = frames.substring(0, 288) + "0".repeat(12) + frames.substring(300);
        assertEquals(1, analyze(hex, 50000, 9600, 0).validMessages());
    }

    @Test
    void requiresSyncFrameLengthAndSymbolRate()
    {
        assertEquals(0, analyze(HvdTestSignal.randomHex(288 * BUSY_FRAMES, new Random(4)), 50000, 9600, 0.08).score());
        assertEquals(0, analyze(HvdTestSignal.randomFrames(BUSY_FRAMES, 5), 50000, 4800, 0.08).score());
        assertEquals(0, analyze(HvdTestSignal.randomFrames(1, 6), 50000, 9600, 0).score());

        //Same sync, at an interval that isn't a multiple of the frame length
        Random random = new Random(7);
        StringBuilder sb = new StringBuilder();
        for(int x = 0; x < BUSY_FRAMES; x++)
        {
            sb.append(HvdTestSignal.SYNC).append(HvdTestSignal.randomHex(300, random));
        }
        assertEquals(0, analyze(sb.toString(), 50000, 9600, 0.08).score());
    }

    private static CandidateResult analyze(String hex, int rate, int baud, double noise)
    {
        HvdSmrCandidate candidate = new HvdSmrCandidate();
        candidate.start(rate);
        ComplexSamples samples = HvdTestSignal.modulate(hex, rate, baud, 570, noise);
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
