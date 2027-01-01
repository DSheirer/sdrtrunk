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
package io.github.dsheirer.module.decode.tonealert;

import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StationAlertToneSetTest
{
    @Test
    void legacyToneFieldsBecomeOneTwoToneSet()
    {
        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setToneAlertEnabled(true);
        config.setToneAlertToneA(1153.4);
        config.setToneAlertToneB(1357.6);

        assertTrue(config.isToneAlertConfigured());
        assertEquals(1, config.getConfiguredToneSets().size());
        assertEquals(StationAlertToneSet.Kind.TWO_TONE, config.getConfiguredToneSets().getFirst().getKind());
        assertEquals(1153.4, config.getConfiguredToneSets().getFirst().getToneA());
    }

    @Test
    void channelCanHaveATwoToneSetAndALongToneSet()
    {
        StationAlertToneSet twoTone = new StationAlertToneSet();
        twoTone.setToneA(1153.4);
        twoTone.setToneB(1357.6);
        twoTone.setAlertSound("/tmp/station.wav");

        StationAlertToneSet longTone = new StationAlertToneSet();
        longTone.setKind(StationAlertToneSet.Kind.LONG_TONE);
        longTone.setLongTone(900.0);
        longTone.setMinimumLongMilliseconds(2500);
        longTone.setAlertSound("/tmp/group.wav");

        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setToneAlertEnabled(true);
        config.setToneAlertToneSets(List.of(twoTone, longTone));

        assertTrue(config.isToneAlertConfigured());
        assertEquals(2, config.getConfiguredToneSets().size());
        assertEquals("/tmp/group.wav", config.getConfiguredToneSets().get(1).getAlertSound());
        assertEquals("Long tone 900.0 Hz", config.getConfiguredToneSets().get(1).getDescription());
    }

    @Test
    void secondToneSetAlertsTheGate()
    {
        StationAlertToneSet first = new StationAlertToneSet();
        first.setToneA(600);
        first.setToneB(800);
        StationAlertToneSet second = new StationAlertToneSet();
        second.setToneA(TwoToneDetectorTest.TONE_A);
        second.setToneB(TwoToneDetectorTest.TONE_B);

        final int[] pages = {0};
        ToneAlertGate gate = new ToneAlertGate(List.of(first, second), 1.5, 30, new ToneAlertGate.CallControl()
        {
            @Override
            public void callStart() {}

            @Override
            public void callContinuation() {}

            @Override
            public void callEnd() {}
        }, () -> 0L, () -> false);
        gate.setPageListener(() -> pages[0]++);

        float[] page = AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B);
        boolean alerted = false;

        for(int offset = 0; offset + 160 <= page.length; offset += 160)
        {
            float[] buffer = new float[160];
            System.arraycopy(page, offset, buffer, 0, 160);

            if(gate.process(buffer) != null && gate.isAlerting())
            {
                alerted = true;
            }
        }

        assertEquals(1, pages[0]);
        assertTrue(alerted);
        assertTrue(gate.getDescription().contains(String.valueOf(TwoToneDetectorTest.TONE_A)));
    }

    @Test
    void longToneSetAlertsTheGate()
    {
        StationAlertToneSet longTone = new StationAlertToneSet();
        longTone.setKind(StationAlertToneSet.Kind.LONG_TONE);
        longTone.setLongTone(TwoToneDetectorTest.TONE_A);
        longTone.setMinimumLongMilliseconds(3000);

        final int[] pages = {0};
        ToneAlertGate gate = new ToneAlertGate(List.of(longTone), 1.5, 30, new ToneAlertGate.CallControl()
        {
            @Override
            public void callStart() {}

            @Override
            public void callContinuation() {}

            @Override
            public void callEnd() {}
        }, () -> 0L, () -> false);
        gate.setPageListener(() -> pages[0]++);

        float[] tone = AudioSignals.tone(TwoToneDetectorTest.TONE_A, 3000);
        boolean alerted = false;

        for(int offset = 0; offset + 160 <= tone.length; offset += 160)
        {
            float[] buffer = new float[160];
            System.arraycopy(tone, offset, buffer, 0, 160);

            if(gate.process(buffer) != null && gate.isAlerting())
            {
                alerted = true;
            }
        }

        assertEquals(1, pages[0]);
        assertTrue(alerted);
        assertTrue(gate.getDescription().contains("Long tone"));
    }
}
